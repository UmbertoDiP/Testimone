package com.genoma.shiftrecorder.data.vault.groups

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GroupClassifierTest {

    @Test
    fun `classifies work family and friends with sensible names`() {
        val threads = listOf(
            ThreadSignal("wa:ufficio_nord", "Turni Ufficio Nord", messageCount = 45, isWhatsAppGroup = true),
            ThreadSignal("wa:mamma", "Mamma", messageCount = 30, isWhatsAppGroup = false),
            ThreadSignal("wa:calcetto", "Calcetto Giovedi", messageCount = 25, isWhatsAppGroup = true),
        )

        val result = GroupClassifier.classify(threads = threads, isAdmin = false)

        assertEquals(3, result.suggestions.size)
        assertTrue(result.suggestions.any { it.kind == GroupRules.KIND_WORK && it.name == "Turni Ufficio Nord" })
        assertTrue(result.suggestions.any { it.kind == GroupRules.KIND_FAMILY && it.name == "Famiglia" })
        assertTrue(result.suggestions.any { it.kind == GroupRules.KIND_FRIENDS && it.name == "Calcetto Giovedi" })
        assertTrue(result.suggestions.all { !it.autoApproved })
    }

    @Test
    fun `normal user capped at 3 suggestions per round`() {
        val threads = listOf(
            ThreadSignal("wa:w1", "Ufficio Milano", messageCount = 50, isWhatsAppGroup = true),
            ThreadSignal("wa:w2", "Cantiere Roma", messageCount = 40, isWhatsAppGroup = true),
            ThreadSignal("wa:f1", "Famiglia Rossi", messageCount = 35, isWhatsAppGroup = true),
            ThreadSignal("wa:a1", "Calcetto", messageCount = 30, isWhatsAppGroup = true),
            ThreadSignal("wa:a2", "Vacanze Mare", messageCount = 20, isWhatsAppGroup = true),
        )

        val userRes = GroupClassifier.classify(threads = threads, isAdmin = false)
        assertEquals(3, userRes.suggestions.size)
        assertEquals(5, userRes.totalCandidatesFound)
        assertTrue(userRes.suggestions.all { !it.autoApproved })
    }

    @Test
    fun `admin auto approves all detected groups without cap`() {
        val threads = listOf(
            ThreadSignal("wa:w1", "Ufficio Milano", messageCount = 50, isWhatsAppGroup = true),
            ThreadSignal("wa:w2", "Cantiere Roma", messageCount = 40, isWhatsAppGroup = true),
            ThreadSignal("wa:f1", "Famiglia", messageCount = 35, isWhatsAppGroup = true),
            ThreadSignal("wa:a1", "Calcetto", messageCount = 30, isWhatsAppGroup = true),
            ThreadSignal("wa:a2", "Vacanze Mare", messageCount = 20, isWhatsAppGroup = true),
        )

        val adminRes = GroupClassifier.classify(threads = threads, isAdmin = true)
        assertEquals(5, adminRes.suggestions.size)
        assertTrue(adminRes.suggestions.all { it.autoApproved })
    }

    @Test
    fun `rejected group is never suggested again`() {
        val threads = listOf(
            ThreadSignal("wa:calcetto", "Calcetto Giovedi", messageCount = 25, isWhatsAppGroup = true),
            ThreadSignal("wa:mamma", "Mamma", messageCount = 20, isWhatsAppGroup = false),
        )

        val first = GroupClassifier.classify(threads = threads, isAdmin = false)
        val calcetto = first.suggestions.first { it.kind == GroupRules.KIND_FRIENDS }

        val second = GroupClassifier.classify(
            threads = threads,
            rejectedFingerprints = setOf(calcetto.fingerprint),
            isAdmin = false,
        )

        assertEquals(1, second.skippedRejectedCount)
        assertTrue(second.suggestions.none { it.fingerprint == calcetto.fingerprint })
    }

    @Test
    fun `fallback without address book works on WhatsApp metadata only`() {
        val threads = listOf(
            ThreadSignal("wa:turni", "Turni Reparto", messageCount = 15, isWhatsAppGroup = true),
        )

        val res = GroupClassifier.classify(
            threads = threads,
            contacts = emptyList(),
            addressBookAvailable = false,
            isAdmin = false,
        )

        assertFalse(res.usedAddressBook)
        assertEquals(1, res.suggestions.size)
        assertEquals(GroupRules.KIND_WORK, res.suggestions.first().kind)
    }

    @Test
    fun `address book company creates sensible multiple work groups`() {
        val threads = listOf(
            ThreadSignal("wa:luca", "Luca Bianchi", messageCount = 18, isWhatsAppGroup = false),
            ThreadSignal("wa:sara", "Sara Verdi", messageCount = 14, isWhatsAppGroup = false),
        )
        val contacts = listOf(
            ContactSignal(displayName = "Luca Bianchi", company = "Acme SRL"),
            ContactSignal(displayName = "Sara Verdi", company = "Beta SPA"),
        )

        val res = GroupClassifier.classify(
            threads = threads,
            contacts = contacts,
            addressBookAvailable = true,
            isAdmin = false,
        )

        assertTrue(res.usedAddressBook)
        assertEquals(2, res.suggestions.size)
        assertTrue(res.suggestions.any { it.name == "Lavoro - Acme SRL" })
        assertTrue(res.suggestions.any { it.name == "Lavoro - Beta SPA" })
    }
}

