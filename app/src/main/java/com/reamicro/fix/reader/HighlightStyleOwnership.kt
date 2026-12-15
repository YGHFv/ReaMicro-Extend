package com.reamicro.fix.reader

import java.lang.ref.ReferenceQueue
import java.lang.ref.WeakReference

/** Native text builders retain SpanStyle instances but discard their Range tags. */
internal class HighlightStyleOwnership {
    private class Key(value: Any, queue: ReferenceQueue<Any>? = null) : WeakReference<Any>(value, queue) {
        private val hash = System.identityHashCode(value)
        override fun hashCode() = hash
        override fun equals(other: Any?): Boolean =
            this === other || other is Key && get()?.let { it === other.get() } == true
    }

    private val queue = ReferenceQueue<Any>()
    private val tags = HashMap<Key, String>()

    @Synchronized
    fun tagFor(style: Any, tag: String): String {
        while (true) tags.remove(queue.poll() ?: break)
        if (HighlightOwnedRanges.isOwned(tag)) {
            tags[Key(style, queue)] = tag
            return tag
        }
        return if (tag.isEmpty()) tags[Key(style)] ?: tag else tag
    }

    @Synchronized
    fun clear() {
        tags.clear()
        while (queue.poll() != null) Unit
    }
}
