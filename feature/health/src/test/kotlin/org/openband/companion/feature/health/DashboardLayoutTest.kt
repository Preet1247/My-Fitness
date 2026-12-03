package org.openband.companion.feature.health

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.openband.companion.feature.health.dashboard.DashboardBlock
import org.openband.companion.feature.health.dashboard.DashboardCard
import org.openband.companion.feature.health.dashboard.DashboardLayout
import org.openband.companion.feature.health.dashboard.blocks

class DashboardLayoutTest {
    @Test fun defaultShowsEveryCardOnce() {
        val l = DashboardLayout.DEFAULT
        assertEquals(DashboardCard.entries, l.order)
        assertTrue(l.hidden.isEmpty())
        assertEquals(DashboardCard.entries, l.visible)
    }

    @Test fun moveUpAndDownKeepsAllCards() {
        val l = DashboardLayout.DEFAULT.move(DashboardCard.SLEEP, -2).move(DashboardCard.DEVICE, 1)
        assertEquals(DashboardCard.entries.toSet(), l.order.toSet())
        assertEquals(DashboardCard.entries.size, l.order.size)
        assertEquals(DashboardCard.ACTIVITY, l.order[0])
        assertEquals(DashboardCard.DEVICE, l.order[1])
        assertEquals(DashboardCard.SLEEP, l.order[2])
    }

    @Test fun moveAtEdgesIsNoOp() {
        val l = DashboardLayout.DEFAULT
        assertEquals(l, l.move(DashboardCard.DEVICE, -1))
        assertFalse(l.canMove(DashboardCard.DEVICE, -1))
        assertEquals(l, l.move(DashboardCard.WORKOUTS, 1))
        assertTrue(l.canMove(DashboardCard.DEVICE, 1))
    }

    @Test fun hideAndShow() {
        val hidden = DashboardLayout.DEFAULT.toggle(DashboardCard.SPO2)
        assertTrue(hidden.isHidden(DashboardCard.SPO2))
        assertFalse(DashboardCard.SPO2 in hidden.visible)
        assertTrue(DashboardCard.SPO2 in hidden.order)
        assertFalse(hidden.toggle(DashboardCard.SPO2).isHidden(DashboardCard.SPO2))
    }

    @Test fun persistedIdsRoundTrip() {
        val l = DashboardLayout.DEFAULT.move(DashboardCard.STRESS, -3).toggle(DashboardCard.WORKOUTS)
        assertEquals(l, DashboardLayout.from(l.orderIds(), l.hiddenIds()))
    }

    @Test fun fromIgnoresUnknownAndDuplicatesAndAppendsMissing() {
        val l = DashboardLayout.from(listOf("SLEEP", "BOGUS", "SLEEP", "DEVICE"), setOf("NOPE", "DEVICE"))
        assertEquals(listOf(DashboardCard.SLEEP, DashboardCard.DEVICE), l.order.take(2))
        assertEquals(DashboardCard.entries.toSet(), l.order.toSet())
        assertEquals(DashboardCard.entries.size, l.order.size)
        assertEquals(setOf(DashboardCard.DEVICE), l.hidden)
    }

    @Test fun emptyPersistedStateIsDefault() {
        assertEquals(DashboardLayout.DEFAULT, DashboardLayout.from(emptyList(), emptySet()))
    }

    @Test fun blocksGroupConsecutiveTiles() {
        val b = DashboardLayout.DEFAULT.toggle(DashboardCard.SLEEP).blocks()
        assertEquals(DashboardBlock.Wide(DashboardCard.DEVICE), b[0])
        assertEquals(DashboardBlock.Wide(DashboardCard.ACTIVITY), b[1])
        val tiles = b[2] as DashboardBlock.Tiles
        assertEquals(
            listOf(DashboardCard.HEART_RATE, DashboardCard.RESTING_HR, DashboardCard.SPO2, DashboardCard.STRESS, DashboardCard.WORKOUTS),
            tiles.cards,
        )
        assertEquals(3, b.size)
    }

    @Test fun blocksSplitTilesAroundWideCards() {
        val l = DashboardLayout.DEFAULT.move(DashboardCard.ACTIVITY, 3)
        val b = l.blocks()
        assertTrue(b.any { it is DashboardBlock.Wide && it.card == DashboardCard.ACTIVITY })
        assertTrue(b.count { it is DashboardBlock.Tiles } >= 2)
    }

    @Test fun allHiddenGivesNoBlocks() {
        val l = DashboardCard.entries.fold(DashboardLayout.DEFAULT) { acc, c -> acc.setHidden(c, true) }
        assertTrue(l.blocks().isEmpty())
    }
}
