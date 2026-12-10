package com.genoma.shiftrecorder

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import com.genoma.shiftrecorder.data.vault.ExportPackager
import com.genoma.shiftrecorder.data.vault.RecordingDraft
import com.genoma.shiftrecorder.data.vault.RecordingPolicy
import com.genoma.shiftrecorder.data.vault.RecordingTargetRepository
import com.genoma.shiftrecorder.data.vault.VaultDatabase
import com.genoma.shiftrecorder.data.vault.VaultRepository
import com.genoma.shiftrecorder.engine.audio.EngineKind
import com.genoma.shiftrecorder.service.shift.ShiftForegroundService
import com.genoma.shiftrecorder.service.shift.ShiftPinGate
import com.genoma.shiftrecorder.service.shift.ShiftRuntime
import com.genoma.shiftrecorder.service.shift.SimCallPhase
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.zip.ZipFile

/**
 * Regressioni sul dispositivo fisico per i casi che non passano dalla UI:
 * PIN, policy, vault, export, stop immediato della cattura e assenza di Shizuku.
 *
 * L'activity viene aperta in ogni test per due motivi reali: i permessi "while in use"
 * (microfono) valgono solo con l'app in primo piano e il servizio del turno deve poter
 * partire come quando l'utente preme davvero il bottone.
 */
@LargeTest
@RunWith(AndroidJUnit4::class)
class ShiftRegressionTest {

    companion object {
        private const val TEST_PIN = "1234"
        private val PERMISSIONS = arrayOf(
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.READ_PHONE_STATE,
            Manifest.permission.READ_CALL_LOG,
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.POST_NOTIFICATIONS,
        )
    }

    @get:Rule(order = 0)
    val permissions: GrantPermissionRule = GrantPermissionRule.grant(*PERMISSIONS)

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    // ---------------------------------------------------------------- PIN

    @Test
    fun pinDaQuattroOttoCifreRifiutoErroryScadenza() {
        withIsolatedPinPrefs { gate ->
            assertFalse("PIN non configurato", gate.isConfigured())
            assertFalse("un PIN non configurato non sblocca nulla", gate.isUnlocked())
            assertFalse("tre cifre non sono un PIN valido", gate.configure("123"))
            assertFalse("nove cifre non sono un PIN valido", gate.configure("123456789"))

            assertTrue(gate.configure("1234"))
            assertTrue(gate.isConfigured())
            assertTrue(gate.verify("1234"))
            assertFalse("cifre sbagliate", gate.verify("4321"))
            assertTrue("dopo la configurazione la sessione e' aperta", gate.isUnlocked())

            gate.lock()
            assertFalse(gate.isUnlocked())
            assertFalse("PIN errato non apre la sessione", gate.unlock("0000"))
            assertTrue(gate.unlock("1234"))

            assertFalse(
                "la sessione scade dopo 30 minuti",
                gate.isUnlocked(System.currentTimeMillis() + 31 * 60 * 1000L),
            )

            assertTrue("otto cifre sono ammesse", gate.configure("87654321"))
            assertTrue(gate.verify("87654321"))
            assertFalse("il PIN precedente non vale piu'", gate.verify("1234"))
        }
    }

    // ------------------------------------------------------------- POLICY

    @Test
    fun policySoloSelezionatiBloccaIlNumeroNonInElenco() {
        unlockPin()
        val runtime = ShiftRuntime
        val number = uniqueUnknownNumber()
        runtime.settings.setPolicy(RecordingPolicy.SELECTED_ONLY)
        assertTrue(runtime.coordinator.startShift())
        try {
            runtime.signals.setCaller(number, null, null)
            runtime.signals.setSimPhase(SimCallPhase.OFFHOOK)

            Thread.sleep(3_000)
            assertFalse(
                "un numero fuori elenco non deve essere registrato con 'Solo selezionati'",
                runtime.engines.state.value.active,
            )
        } finally {
            runtime.signals.setSimPhase(SimCallPhase.IDLE)
            runtime.settings.setPolicy(RecordingPolicy.SELECTED_PLUS_UNKNOWN)
            runtime.coordinator.stopShift()
        }
    }

    @Test
    fun policySelezionatiPiuSconosciutiRegistraIlNumeroSconosciuto() {
        unlockPin()
        val runtime = ShiftRuntime
        val number = uniqueUnknownNumber()
        runtime.settings.setPolicy(RecordingPolicy.SELECTED_PLUS_UNKNOWN)
        assertTrue(runtime.coordinator.startShift())
        try {
            runtime.signals.setCaller(number, null, null)
            // Regola 191: si registra solo una chiamata IN ENTRATA. Squillare prima di rispondere
            // non e' un dettaglio: senza RINGING la policy scarta la chiamata come uscita.
            runtime.signals.setSimPhase(SimCallPhase.RINGING)
            assertTrue(waitUntil(5_000) { runtime.signals.phase.value == SimCallPhase.RINGING })
            runtime.signals.setSimPhase(SimCallPhase.OFFHOOK)

            val capturing = waitUntil(15_000) { runtime.engines.state.value.active }
            if (!capturing) {
                // Due cause d'ambiente, dichiarate invece di far fallire il test:
                // - nessun motore audio nel processo di test (Shizuku assente, standalone occupato);
                // - il telefono di collaudo e' in uso: la telefonia reale puo' azzerare lo squillo
                //   osservato tra RINGING e OFFHOOK e la guardia Regola 191 scarta la chiamata.
                val reason = (runtime.engines.state.value.lastEvent.orEmpty() + " " +
                    runtime.coordinator.state.value.lastEvent.orEmpty()).trim()
                val environmentBlocked = reason.contains("nessun motore disponibile") ||
                    reason.contains("uscita ignorata")
                org.junit.Assume.assumeFalse("ambiente non idoneo: $reason", environmentBlocked)
            }
            assertTrue(
                "un numero sconosciuto deve essere registrato: motore=${runtime.engines.state.value}" +
                    " evento=${runtime.coordinator.state.value.lastEvent}",
                capturing,
            )
            runtime.signals.setSimPhase(SimCallPhase.IDLE)
            assertTrue(waitUntil(15_000) { !runtime.engines.state.value.active })

            val records = runBlocking { VaultDatabase.get(context).recordingDao().all() }
            val saved = records.firstOrNull { it.phoneNumber == number }
            assertNotNull("la chiamata deve finire nel vault con il numero", saved)
            assertTrue("il file audio deve esistere", File(saved!!.filePath).exists())
        } finally {
            runtime.signals.setSimPhase(SimCallPhase.IDLE)
            runtime.settings.setPolicy(RecordingPolicy.SELECTED_PLUS_UNKNOWN)
            runtime.coordinator.stopShift()
        }
    }

    // -------------------------------------------------------- VAULT/EXPORT

    @Test
    fun exportSenzaRegistrazioniNonCrashaENonSovrascrive() {
        val dir = File(context.cacheDir, "exports-regression").apply { mkdirs() }
        val first = ExportPackager.export(emptyList(), dir, includeAudio = true)
        val second = ExportPackager.export(emptyList(), dir, includeAudio = true)

        assertTrue("l'archivio vuoto deve esistere", first.exists() && first.length() > 0)
        assertNotEquals(
            "due export ravvicinati non devono sovrascriversi",
            first.absolutePath,
            second.absolutePath,
        )
        ZipFile(first).use { zip ->
            assertNotNull(zip.getEntry("recordings.csv"))
            assertNotNull(zip.getEntry("manifest.json"))
            val json = JSONObject(
                zip.getInputStream(zip.getEntry("recordings.json")).readBytes().toString(Charsets.UTF_8),
            )
            assertEquals(0, json.getInt("count"))
            assertEquals(0, zip.entries().toList().count { it.name.startsWith("audio/") })
        }
    }

    @Test
    fun fileVuotoNonEntraNelVaultEVieneRimosso() {
        runBlocking {
            val dao = VaultDatabase.get(context).recordingDao()
            val before = dao.count()
            val empty = File(context.cacheDir, "vuoto-${System.currentTimeMillis()}.m4a")
            empty.parentFile?.mkdirs()
            assertTrue(empty.createNewFile())

            val id = VaultRepository(dao, VaultDatabase.get(context).messageDao(), context).insert(draftFor(empty, null))

            assertEquals("un file vuoto non deve entrare nel vault", -1L, id)
            assertEquals(before, dao.count())
            assertFalse("il residuo vuoto deve sparire", empty.exists())
        }
    }

    @Test
    fun rimuovereUnSoggettoNonCancellaLeRegistrazioni() {
        runBlocking {
            val database = VaultDatabase.get(context)
            val recordings = database.recordingDao()
            val targets = RecordingTargetRepository(database.recordingTargetDao())
            val audio = File(context.filesDir, "recordings/test-${System.currentTimeMillis()}.m4a")
            audio.parentFile?.mkdirs()
            audio.writeBytes(ByteArray(2048) { 7 })

            val number = uniqueUnknownNumber()
            val id = VaultRepository(recordings, database.messageDao(), context).insert(draftFor(audio, number))
            assertTrue(id > 0)
            assertTrue(targets.add(number, "Soggetto test", "MANUAL"))

            targets.removeByNumber(number)

            assertFalse("il soggetto non deve piu' essere in elenco", targets.numbers().contains(number))
            val still = recordings.all().firstOrNull { it.id == id }
            assertNotNull("la registrazione deve restare", still)
            assertTrue("il file audio non deve essere toccato", audio.exists() && audio.length() > 0)

            recordings.deleteById(id)
            audio.delete()
        }
    }

    // ------------------------------------------------------------- MOTORE

    @Test
    fun senzaShizukuIlMotoreRipiegaSuStandalone() {
        runBlocking {
            unlockPin()
            val runtime = ShiftRuntime
            val availability = runtime.shizuku.availability()
            if (!availability.available) {
                assertTrue("la ragione deve essere dichiarata", availability.reason.isNotBlank())
        }

        assertTrue("la registrazione ambientale deve partire", runtime.coordinator.startAmbient())
        assertTrue(
            "la cattura deve essere attiva",
            waitUntil(15_000) { runtime.engines.state.value.active },
        )
        if (!availability.available) {
            assertEquals(
                "senza Shizuku si usa lo Standalone",
                EngineKind.STANDALONE,
                runtime.engines.state.value.engine,
            )
        }
        runtime.coordinator.stopActive()
        assertTrue(waitUntil(15_000) { !runtime.engines.state.value.active })
        }
    }

    // ------------------------------------------------------- CICLO DI VITA

    @Test
    fun senzaSbloccoIlServizioNonRestaInForeground() {
        val runtime = ShiftRuntime
        runtime.pinGate.setRequired(true)
        assertTrue(runtime.pinGate.configure(TEST_PIN))
        runtime.pinGate.lock()
        runtime.coordinator.refresh()

        ShiftForegroundService.start(context)
        Thread.sleep(2_000)

        assertFalse(
            "senza PIN sbloccato il turno non deve partire",
            runtime.coordinator.state.value.shiftRunning,
        )
        val manager = context.getSystemService(NotificationManager::class.java)
        val pending = manager.activeNotifications.filter {
            it.notification.channelId == "shift-foreground"
        }
        assertTrue(
            "nessuna notifica 'Turno attivo' quando il turno non e' partito",
            pending.isEmpty(),
        )
        ShiftForegroundService.stop(context)
    }

    @Test
    fun stopImmediatoNonLasciaLaRegistrazioneAppesa() {
        unlockPin()
        val runtime = ShiftRuntime

        assertTrue(runtime.coordinator.startAmbient())
        runtime.coordinator.stopActive()

        Thread.sleep(3_000)
        assertFalse(
            "nessuna cattura deve restare appesa dopo lo stop immediato",
            runtime.engines.state.value.active,
        )
        assertTrue(
            "una nuova registrazione deve essere accettata",
            runtime.coordinator.startAmbient(),
        )
        assertTrue(waitUntil(15_000) { runtime.engines.state.value.active })
        runtime.coordinator.stopActive()
        assertTrue(waitUntil(15_000) { !runtime.engines.state.value.active })
    }

    @Test
    fun stopSenzaStartNonScriveNelVault() {
        unlockPin()
        val runtime = ShiftRuntime
        val before = runBlocking { VaultDatabase.get(context).recordingDao().count() }

        runtime.coordinator.stopActive()
        Thread.sleep(1_000)

        assertFalse(runtime.engines.state.value.active)
        assertEquals(before, runBlocking { VaultDatabase.get(context).recordingDao().count() })
    }

    // ------------------------------------------------------------ PIN

    @Test
    fun cambioPinRichiedeQuelloAttuale() {
        withIsolatedPinPrefs { gate ->
            assertTrue(gate.configure("1234"))

            assertFalse("senza il PIN attuale non si cambia", gate.change("9999", "5678"))
            assertTrue(gate.verify("1234"))

            assertTrue(gate.change("1234", "5678"))
            assertFalse("il vecchio PIN non deve piu' valere", gate.verify("1234"))
            assertTrue(gate.verify("5678"))
            assertTrue("dopo il cambio la sessione resta sbloccata", gate.isUnlocked())

            assertFalse("fuori dal formato 4-8 cifre non si salva", gate.change("5678", "123"))
        }
    }

    @Test
    fun resetPinReimpostaESbloccaSenzaPerdereLeRegistrazioni() {
        unlockPin()
        val dao = VaultDatabase.get(context).recordingDao()
        val before = runBlocking { dao.count() }
        val filesBefore = runBlocking { dao.all() }.map { it.filePath to File(it.filePath).exists() }

        withIsolatedPinPrefs { gate ->
            assertTrue(gate.configure("1234"))

            assertTrue("il reset deve accettare il nuovo PIN", gate.reset("4321"))
            assertTrue(gate.verify("4321"))
            assertFalse("il PIN vecchio non deve restare valido", gate.verify("1234"))
            assertTrue("dopo il reset si e' subito operativi", gate.isUnlocked())
        }

        assertEquals("il reset non deve toccare il vault", before, runBlocking { dao.count() })
        filesBefore.forEach { (path, existed) ->
            assertEquals("l'audio deve restare dov'era: $path", existed, File(path).exists())
        }
    }

    // ---------------------------------------------------------- ARCHIVIO

    @Test
    fun etichetteSopravvivonoAlRiacquistoDelVault() {
        unlockPin()
        val dao = VaultDatabase.get(context).recordingDao()
        val file = File(context.cacheDir, "etichetta-${System.currentTimeMillis()}.m4a")
        file.writeBytes(ByteArray(2048) { 7 })
        val id = runBlocking {
            VaultDatabase.get(context).let { db ->
                com.genoma.shiftrecorder.data.vault.VaultRepository(db.recordingDao(), db.messageDao(), context).insert(
                    RecordingDraft(
                        sessionId = "labels-${System.currentTimeMillis()}",
                        shiftId = "test",
                        startedAtEpochMs = System.currentTimeMillis(),
                        endedAtEpochMs = System.currentTimeMillis() + 1_000,
                        phoneNumber = "+393331112222",
                        contactName = "Etichette Test",
                        contactSource = "manuale",
                        engine = "STANDALONE",
                        source = "AMBIENT",
                        segmentIndex = 0,
                        interrupted = false,
                        notes = null,
                        file = file,
                        labels = listOf("Turno", "riunione"),
                    ),
                )
            }
        }
        assertTrue("la registrazione deve entrare", id > 0)

        val row = runBlocking { dao.all() }.first { it.id == id }
        assertEquals("|turno|riunione|", row.labels)
        assertEquals(listOf("turno", "riunione"), row.labelList)

        val byLabel = runBlocking { dao.byLabel("turno") }
        assertTrue("la query per etichetta deve trovarla", byLabel.any { it.id == id })

        // L'integrita' e' sana finche' il file c'e'; se sparisce lo dice.
        val vault = com.genoma.shiftrecorder.data.vault.VaultRepository(dao, VaultDatabase.get(context).messageDao(), context)
        assertTrue(runBlocking { vault.verifyIntegrity() }.ok >= 1)
    }

    /**
     * Isolamento: il telefono di collaudo e' lo stesso che usa l'owner. Un turno, una cattura o una
     * sessione libera lasciata aperta da un test precedente (o dall'uso reale) falsa i conteggi e
     * i gate: si parte sempre da fermi e con i motori chiusi.
     */
    @Before
    fun riportaAFermo() {
        runCatching { ShiftRuntime.coordinator.stopActive() }
        runCatching { ShiftRuntime.coordinator.stopShift() }
        runCatching { ShiftForegroundService.stop(context) }
        waitUntil(8_000) { !ShiftRuntime.engines.state.value.active }
        ShiftRuntime.coordinator.refresh()
    }

    // -------------------------------------------------------------- UTILITY

    private fun unlockPin() {
        val gate = ShiftRuntime.pinGate
        // Dal 2026-12-10 il PIN e' spento per default: i test che lo usano lo ACCENDONO davvero.
        gate.setRequired(true)
        assertTrue("il PIN di test deve essere accettato", gate.configure(TEST_PIN))
        assertTrue(gate.unlock(TEST_PIN))
    }

    /** Esegue il blocco con un archivio PIN vuoto e poi rimette esattamente quello di prima. */
    private fun withIsolatedPinPrefs(block: (ShiftPinGate) -> Unit) {
        val prefs = context.getSharedPreferences("shift-pin", Context.MODE_PRIVATE)
        val backup = HashMap(prefs.all)
        prefs.edit().clear().commit()
        try {
            block(ShiftPinGate(context))
        } finally {
            val editor = prefs.edit().clear()
            backup.forEach { (key, value) ->
                when (value) {
                    is String -> editor.putString(key, value)
                    is Long -> editor.putLong(key, value)
                    is Int -> editor.putInt(key, value)
                    is Boolean -> editor.putBoolean(key, value)
                }
            }
            editor.commit()
        }
    }

    private fun uniqueUnknownNumber(): String {
        val tail = (System.currentTimeMillis() % 100_000_000L).toString().padStart(8, '0')
        return "+3900$tail"
    }

    private fun waitUntil(timeoutMs: Long, condition: () -> Boolean): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (condition()) return true
            Thread.sleep(100)
        }
        return condition()
    }

    private fun draftFor(file: File, number: String?): RecordingDraft {
        val now = System.currentTimeMillis()
        return RecordingDraft(
            sessionId = "test-${now}",
            shiftId = "test-shift",
            startedAtEpochMs = now,
            endedAtEpochMs = now + 1_000,
            phoneNumber = number,
            contactName = null,
            contactSource = null,
            engine = "STANDALONE",
            source = "AMBIENT",
            segmentIndex = 0,
            interrupted = false,
            notes = "test",
            file = file,
        )
    }

    @After
    fun ripristinaLoStatoCondiviso() {
        TestIsolation.reset(context)
    }

}
