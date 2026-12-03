package org.openband.companion.feature.devices

import androidx.room.Room
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.openband.companion.core.bluetooth.ConnectionEvent
import org.openband.companion.core.database.AppDatabase
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DeviceRepositoryTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: DeviceRepository
    private var now = 1_000L

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), AppDatabase::class.java).allowMainThreadQueries().build()
        repo = DeviceRepository(db) { now }
    }
    @After fun tearDown() { db.close() }

    @Test fun addingTheSameAddressTwiceKeepsOneProfile() = runBlocking {
        val a = repo.add("Band", "AA:BB:CC:DD:EE:FF")
        val b = repo.add("Other name", "AA:BB:CC:DD:EE:FF")
        assertEquals(a.id, b.id)
        assertEquals(1, repo.allDevices.first().size)
    }

    @Test fun profileDefaultsAreUnknownAndOff() = runBlocking {
        val d = repo.add(null, "AA:BB:CC:DD:EE:01")
        assertEquals("Band", d.name)
        assertNull(d.firmware); assertEquals("", d.capabilities); assertEquals(false, d.autoReconnect)
    }

    @Test fun autoReconnectFlagPersistsAndIsQueryable() = runBlocking {
        val a = repo.add("A", "AA:BB:CC:DD:EE:01"); repo.add("B", "AA:BB:CC:DD:EE:02")
        repo.setAutoReconnect(a.id, true)
        assertEquals(listOf(a.id), repo.autoReconnectDevices().map { it.id })
    }

    @Test fun forgetRemovesProfileAndEverythingRecordedForIt() = runBlocking {
        val d = repo.add("A", "AA:BB:CC:DD:EE:01")
        repo.log(d.id, ConnectionEvent(1, "Connecting", null))
        repo.addBatteryReading(d.id, 80, false)
        repo.checkpoints.save(d.id, "steps", 5, 5)
        repo.forget(d.id)
        assertTrue(repo.allDevices.first().isEmpty())
        assertTrue(repo.recentLog(d.id).first().isEmpty())
        assertNull(repo.latestBattery(d.id).first())
        assertNull(repo.checkpoints.load(d.id, "steps"))
    }

    @Test fun batteryReadingsOutsideZeroToHundredAreRejected() = runBlocking {
        val d = repo.add("A", "AA:BB:CC:DD:EE:01")
        repo.addBatteryReading(d.id, 150, null)
        repo.addBatteryReading(d.id, -1, null)
        assertNull(repo.latestBattery(d.id).first())
        repo.addBatteryReading(d.id, 55, true)
        assertEquals(55, repo.latestBattery(d.id).first())
    }

    @Test fun nicknameIsTrimmedAndBlankClearsIt() = runBlocking {
        val d = repo.add("A", "AA:BB:CC:DD:EE:01")
        repo.setNickname(d.id, "  My band  ")
        assertEquals("My band", repo.get(d.id)!!.nickname)
        repo.setNickname(d.id, "   ")
        assertNull(repo.get(d.id)!!.nickname)
    }

    @Test fun recordConnectedStoresProtocolVersionOnlyWhenRead() = runBlocking {
        val d = repo.add("A", "AA:BB:CC:DD:EE:01")
        now = 5_000
        repo.recordConnected(d.id, null)
        assertEquals(5_000L, repo.get(d.id)!!.lastConnectedMs); assertNull(repo.get(d.id)!!.protocolVersion)
        repo.recordConnected(d.id, "1.2.3")
        assertEquals("1.2.3", repo.get(d.id)!!.protocolVersion)
    }
}
