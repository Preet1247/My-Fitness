package org.openband.companion.feature.health.dashboard

/** Cards the Health dashboard can show. [fullWidth] cards span the grid; the others are tiles. */
enum class DashboardCard(val fullWidth: Boolean) {
    DEVICE(true),
    ACTIVITY(true),
    HEART_RATE(false),
    RESTING_HR(false),
    SLEEP(false),
    SPO2(false),
    STRESS(false),
    WORKOUTS(false),
}

/**
 * Order and visibility of the dashboard cards. Immutable: every edit returns a new layout.
 * [order] always contains every [DashboardCard] exactly once; [hidden] is a subset.
 */
class DashboardLayout private constructor(val order: List<DashboardCard>, val hidden: Set<DashboardCard>) {
    val visible: List<DashboardCard> get() = order.filter { it !in hidden }

    fun isHidden(card: DashboardCard) = card in hidden

    /** Moves [card] by [delta] positions (negative = up) within the full order; no-op at the ends. */
    fun move(card: DashboardCard, delta: Int): DashboardLayout {
        val from = order.indexOf(card)
        val to = (from + delta).coerceIn(0, order.lastIndex)
        if (from < 0 || from == to) return this
        val next = order.toMutableList()
        next.removeAt(from)
        next.add(to, card)
        return DashboardLayout(next, hidden)
    }

    fun canMove(card: DashboardCard, delta: Int): Boolean {
        val from = order.indexOf(card)
        return from >= 0 && from + delta in order.indices
    }

    fun setHidden(card: DashboardCard, hide: Boolean): DashboardLayout =
        DashboardLayout(order, if (hide) hidden + card else hidden - card)

    fun toggle(card: DashboardCard): DashboardLayout = setHidden(card, card !in hidden)

    /** Raw ids for persistence. */
    fun orderIds(): List<String> = order.map { it.name }
    fun hiddenIds(): Set<String> = hidden.map { it.name }.toSet()

    override fun equals(other: Any?) = other is DashboardLayout && other.order == order && other.hidden == hidden
    override fun hashCode() = order.hashCode() * 31 + hidden.hashCode()
    override fun toString() = "DashboardLayout(order=$order, hidden=$hidden)"

    companion object {
        val DEFAULT = DashboardLayout(DashboardCard.entries.toList(), emptySet())

        /**
         * Rebuilds a layout from persisted ids. Unknown ids are dropped, duplicates ignored, and cards that were
         * added in a newer version are appended at the end (visible), so an old saved layout never loses a card.
         */
        fun from(orderIds: List<String>, hiddenIds: Set<String>): DashboardLayout {
            val byName = DashboardCard.entries.associateBy { it.name }
            val known = orderIds.mapNotNull { byName[it] }.distinct()
            val order = known + DashboardCard.entries.filter { it !in known }
            val hidden = hiddenIds.mapNotNull { byName[it] }.toSet()
            return DashboardLayout(order, hidden)
        }
    }
}

/** A row of the visible layout: one full-width card, or a run of consecutive tiles to be placed in a grid. */
sealed interface DashboardBlock {
    data class Wide(val card: DashboardCard) : DashboardBlock
    data class Tiles(val cards: List<DashboardCard>) : DashboardBlock
}

/** Groups the visible cards into blocks, keeping their order: tiles that follow each other share a grid. */
fun DashboardLayout.blocks(): List<DashboardBlock> {
    val out = mutableListOf<DashboardBlock>()
    var run = mutableListOf<DashboardCard>()
    fun flush() { if (run.isNotEmpty()) { out += DashboardBlock.Tiles(run); run = mutableListOf() } }
    for (c in visible) {
        if (c.fullWidth) { flush(); out += DashboardBlock.Wide(c) } else run += c
    }
    flush()
    return out
}
