package com.reamicro.fix.reader

import java.lang.ref.WeakReference

/** Reader-owned pagers and flings. The host includes the mutable spec in Fling.equals/hashCode. */
internal class ReaderAnimationOverrides {
    private val owners = ArrayList<WeakReference<Any>>()

    @Synchronized operator fun contains(value: Any?): Boolean = value != null && owners.any { it.get() === value }

    @Synchronized fun add(value: Any) {
        owners.removeAll { it.get() == null }
        if (value !in this) owners.add(WeakReference(value))
    }
}
