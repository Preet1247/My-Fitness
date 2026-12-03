package org.openband.companion.core.database

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class CsvTest {
    @Test fun escapesSpecialCharacters() {
        assertEquals("plain", Csv.escape("plain"))
        assertEquals("\"a,b\"", Csv.escape("a,b"))
        assertEquals("\"say \"\"hi\"\"\"", Csv.escape("say \"hi\""))
    }

    @Test fun tableHasHeaderAndNullsAreEmpty() {
        val csv = Csv.table(
            Device.serializer(),
            listOf(Device(id = "d1", name = "Band, test", address = "XX", model = null, addedAtMs = 5)),
        )
        assertEquals(
            "id,name,address,model,addedAtMs,lastSyncMs,nickname,firmware,protocolVersion,autoReconnect,lastConnectedMs,capabilities\r\nd1,\"Band, test\",XX,,5,,,,,,,\r\n",
            csv,
        )
    }

    @Test fun emptyTableStillHasHeader() {
        assertEquals("key,value\r\n", Csv.table(AppSetting.serializer(), emptyList()))
    }

    @Test fun bundleJsonRoundTrips() {
        val b = ExportBundle(
            devices = listOf(Device("d", "n", "a", null, 1)),
            steps = listOf(StepSample(1, "d", 10, 99)),
            heartRate = emptyList(), spo2 = emptyList(), stress = emptyList(),
            sleepSessions = emptyList(), sleepSegments = emptyList(), workouts = emptyList(),
            settings = listOf(AppSetting("k", "v")),
        )
        val json = Json { encodeDefaults = true }
        assertEquals(b, json.decodeFromString(ExportBundle.serializer(), json.encodeToString(ExportBundle.serializer(), b)))
    }
}
