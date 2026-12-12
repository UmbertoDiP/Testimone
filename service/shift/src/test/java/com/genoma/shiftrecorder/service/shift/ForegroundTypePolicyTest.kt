package com.genoma.shiftrecorder.service.shift

import android.content.pm.ServiceInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ForegroundTypePolicyTest {

    // Android 15 uccide un servizio DATA_SYNC oltre 6 ore: quel bit non deve mai comparire.
    @Test
    fun non_chiede_mai_data_sync() {
        for (sdk in 31..35) {
            for (mic in listOf(true, false)) {
                val type = ForegroundTypePolicy.types(mic, sdk)
                assertEquals(0, type and ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            }
        }
    }

    @Test
    fun microfono_solo_se_richiesto() {
        assertEquals(
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
            ForegroundTypePolicy.types(true, 33) and ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
        )
        assertEquals(
            0,
            ForegroundTypePolicy.types(false, 33) and ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
        )
    }

    @Test
    fun special_use_da_android_14_in_poi() {
        assertEquals(0, ForegroundTypePolicy.types(true, 33) and ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        assertTrue(ForegroundTypePolicy.types(true, 34) and ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE != 0)
        assertTrue(ForegroundTypePolicy.types(false, 34) and ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE != 0)
    }
}
