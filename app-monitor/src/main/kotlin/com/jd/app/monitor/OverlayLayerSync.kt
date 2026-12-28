package com.jd.app.monitor

/**
 * Keeps one map layer's items in line with its specs, matched by position (ISSUE-DEC27.16-O352 (18)): an item whose
 * spec is unchanged is left alone, a changed one is updated in place, new specs get new items, items past the end are
 * removed. So a new row touches only what it changes, and an open info window stays open.
 */
internal class OverlayLayerSync<S, T>(
    private val create: (S) -> T,
    private val update: (T, S) -> Unit,
    private val remove: (T) -> Unit,
) {
    private val items = mutableListOf<T>()
    private var specs: List<S> = emptyList()

    /** The layer's items, in the order of their specs. */
    val current: List<T> get() = items

    /** Brings the layer to [newSpecs]; true when anything changed, so the map needs a redraw. */
    fun sync(newSpecs: List<S>): Boolean {
        var changed = false
        val common = minOf(specs.size, newSpecs.size)
        for (i in 0 until common) {
            if (specs[i] != newSpecs[i]) {
                update(items[i], newSpecs[i])
                changed = true
            }
        }
        for (i in common until newSpecs.size) {
            val item = create(newSpecs[i])
            update(item, newSpecs[i])
            items.add(item)
            changed = true
        }
        while (items.size > newSpecs.size) {
            remove(items.removeAt(items.lastIndex))
            changed = true
        }
        specs = newSpecs
        return changed
    }
}
