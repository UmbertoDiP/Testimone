package com.genoma.testimone.bridge.starter

import com.genoma.testimone.bridge.api.BridgeAllowlist
import java.util.Locale

/**
 * Costruisce il comando ADB che avvia il servizio privilegiato di Testimone Bridge.
 *
 * Port fedele di Porter (Apache-2.0) `ServiceStarter.commandForUserService`, rebrandizzato su
 * `com.genoma.testimone.bridge`. Il perimetro e' l'allowlist unica di [BridgeAllowlist]: un
 * package diverso non ottiene un comando (fail-closed).
 */
class ServiceStarter {

    companion object {

        private const val USER_SERVICE_CMD_FORMAT = "(CLASSPATH=%s %s%s /system/bin " +
            "--nice-name=%s com.genoma.testimone.bridge.starter.ServiceStarter " +
            "--manager=%s --token=%s --package=%s --class=%s --uid=%d --signers=%s%s)&"

        /** Argomenti di debug per il solo sviluppo: non finiscono mai in una build di release. */
        private val DEBUG_ARGS: String = "-Xcompiler-option --debuggable"

        /** Una parola shell che tiene [value] verbatim: `it's` diventa `'it'\''s'`. */
        fun shellQuote(value: String): String = "'" + value.replace("'", "'\\''") + "'"

        fun commandForUserService(
            appProcess: String,
            managerApkPath: String,
            managerPackageName: String,
            token: String,
            packageName: String,
            classname: String,
            processNameSuffix: String?,
            callingUid: Int,
            signerDigests: Set<String>,
            debug: Boolean,
        ): String {
            require(BridgeAllowlist.allows(managerPackageName)) {
                "managerPackageName fuori allowlist: $managerPackageName"
            }
            require(BridgeAllowlist.allows(packageName)) {
                "packageName fuori allowlist: $packageName"
            }

            val processName = String.format("%s:%s", packageName, processNameSuffix)
            return String.format(
                Locale.ENGLISH,
                USER_SERVICE_CMD_FORMAT,
                shellQuote(managerApkPath),
                shellQuote(appProcess),
                if (debug) " $DEBUG_ARGS" else "",
                shellQuote(processName),
                shellQuote(managerPackageName),
                shellQuote(token),
                shellQuote(packageName),
                shellQuote(classname),
                callingUid,
                shellQuote(signerDigests.joinToString(",")),
                if (debug) " " + shellQuote("--debug-name=$processName") else "",
            )
        }
    }
}
