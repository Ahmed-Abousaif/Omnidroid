package com.omnidroid.touchinput.radial.ui

/** Access-ordered cache that evicts the least recently used entry beyond [maxEntries]. UI thread only. */
internal class BoundedLruCache<K : Any, V : Any>(
    private val maxEntries: Int,
) {
    init {
        require(maxEntries > 0) { "maxEntries must be positive" }
    }

    private val entries =
        object : LinkedHashMap<K, V>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>): Boolean = size > maxEntries
        }

    val size: Int get() = entries.size

    operator fun contains(key: K): Boolean = entries.containsKey(key)

    inline fun getOrPut(
        key: K,
        create: () -> V,
    ): V = get(key) ?: create().also { put(key, it) }

    fun get(key: K): V? = entries[key]

    fun put(
        key: K,
        value: V,
    ) {
        entries[key] = value
    }

    fun clear() = entries.clear()
}
