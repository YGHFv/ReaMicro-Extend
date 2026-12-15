package com.reamicro.fix.online.download

internal object OnlineOnDemandPrefetchPlanner {
    val READING_OFFSETS = listOf(1)
    val CATALOG_NEIGHBOR_OFFSETS = emptyList<Int>()

    fun itemRefIndexFromCfi(rawCfi: String): Int? {
        val step = Regex("""^epubcfi\(/\d+/(\d+)(?=[/\[),!])""")
            .find(rawCfi)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: return null
        return step.takeIf { it >= 0 && it % 2 == 0 }
    }

    fun itemRefPositions(indices: List<Int>): Map<Int, Int> {
        val positions = linkedMapOf<Int, Int>()
        val ambiguous = mutableSetOf<Int>()
        indices.forEachIndexed { position, index ->
            if (index < 0 || index % 2 != 0 || index in ambiguous) return@forEachIndexed
            if (positions.putIfAbsent(index, position) != null) {
                positions.remove(index)
                ambiguous += index
            }
        }
        return positions
    }

    fun hostSpinePositionFromCfi(rawCfi: String, positions: Map<Int, Int>): Int? =
        itemRefIndexFromCfi(rawCfi)?.let(positions::get)
}
