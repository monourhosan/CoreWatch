package com.corewatch.companion.face

/** How the Face Gallery orders, searches and relates faces. No Android in here, so it is unit tested. */
object FaceLists {
    /** Faces copied within this time of each other came together (an app update, an import). */
    private const val SAME_BATCH_MS = 60_000L

    /**
     * Newest first: the faces that came with this app version in the order of [latest], then the other batches from
     * new to old. Within a batch the order stays, because that is the order they were meant to be seen in.
     */
    fun newestFirst(faces: List<MarketFaces.Face>, latest: List<String>): List<MarketFaces.Face> {
        val rank = latest.withIndex().associate { (i, n) -> n to i }
        val (new, rest) = faces.partition { it.name in rank }
        val batches = mutableListOf<MutableList<MarketFaces.Face>>()
        rest.sortedWith(compareBy({ it.modified }, { it.name })).forEach { f ->
            val open = batches.lastOrNull()
            if (open != null && f.modified - open.last().modified <= SAME_BATCH_MS) open += f else batches += mutableListOf(f)
        }
        return new.sortedBy { rank[it.name] } + batches.asReversed().flatten()
    }

    /**
     * Which bundled faces an app update copies into the library. [present]: the faces that are there now;
     * [lastVersion]: the bundle that was copied last, null on a first start; [newSince]: the bundle that brought [latest].
     * Faces that are there are refreshed, new ones are added, and what the user deleted is not brought back. Coming
     * from a bundle older than the one before [newSince], everything is copied: what is missing may never have arrived.
     */
    fun toCopy(bundled: List<String>, present: Set<String>, lastVersion: Int?, newSince: Int, latest: List<String>): List<String> {
        val wanted = when {
            lastVersion == null || lastVersion < newSince - 1 -> bundled
            lastVersion < newSince -> bundled.filter { it in present || it in latest }
            else -> bundled.filter { it in present }
        }
        return wanted.sortedBy { latest.indexOf(it) }
    }

    /** Every word of [query] must be in the face's name or in one of its style names. */
    fun matches(face: MarketFaces.Face, query: String): Boolean {
        val words = query.lowercase().split(' ').filter { it.isNotBlank() }
        if (words.isEmpty()) return true
        val text = (listOf(face.name) + (FaceStyles.of(face.name) - FaceStyle.ALL).map { it.label }).joinToString(" ").lowercase()
        return words.all { it in text }
    }

    /** The same design in other colours: names that differ only in the last word ("Globe Blue", "Globe White"). */
    fun similar(face: MarketFaces.Face, all: List<MarketFaces.Face>): List<MarketFaces.Face> {
        val design = face.name.substringBeforeLast(' ', "")
        if (design.isEmpty()) return emptyList()
        return all.filter { it.name != face.name && it.name.substringBeforeLast(' ', "") == design }
    }
}
