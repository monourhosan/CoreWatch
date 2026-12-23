package com.corewatch.companion

import com.corewatch.companion.face.FaceLists
import com.corewatch.companion.face.MarketFaces
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Order, search and "other colours" in the Face Gallery. */
class FaceListsTest {
    private fun face(name: String, seconds: Long = 0) = MarketFaces.Face(File("$name.bin"), name, 1, seconds * 1000)
    private fun List<MarketFaces.Face>.names() = map { it.name }

    @Test fun `newest batch comes first and keeps its own order`() {
        val faces = listOf(face("Old A", 0), face("Old B", 1), face("Mid A", 1000), face("Mid B", 1001), face("New A", 5000), face("New B", 5001))
        assertEquals(listOf("New A", "New B", "Mid A", "Mid B", "Old A", "Old B"), FaceLists.newestFirst(faces.shuffled(), emptyList()).names())
    }

    @Test fun `on a fresh install the latest faces are still first`() {
        val faces = listOf(face("Paper", 0), face("Terminal", 1), face("Live 2 Blue", 2), face("Live 1 Mint", 3))
        assertEquals(
            listOf("Live 1 Mint", "Live 2 Blue", "Paper", "Terminal"),
            FaceLists.newestFirst(faces, listOf("Live 1 Mint", "Live 2 Blue", "Deleted one")).names(),
        )
    }

    @Test fun `no face is lost or doubled`() {
        val faces = (0 until 200).map { face("Face $it", it * 37L) }
        val sorted = FaceLists.newestFirst(faces, listOf("Face 3", "Face 150"))
        assertEquals(200, sorted.size)
        assertEquals(faces.toSet(), sorted.toSet())
    }

    @Test fun `search looks at names and styles, in any order`() {
        val f = face("Tower Red")
        assertTrue(FaceLists.matches(f, ""))
        assertTrue(FaceLists.matches(f, "red"))
        assertTrue(FaceLists.matches(f, " RED tower "))
        assertTrue(FaceLists.matches(f, "neon red"))
        assertFalse(FaceLists.matches(f, "blue"))
        assertFalse(FaceLists.matches(f, "analog"))
    }

    @Test fun `similar faces share everything but the last word`() {
        val all = listOf("Globe Blue", "Globe White", "Live 1 Mint", "Live 1 Coral", "Live 2 Blue", "Paper", "Terminal").map { face(it) }
        assertEquals(listOf("Globe White"), FaceLists.similar(all[0], all).names())
        assertEquals(listOf("Live 1 Coral"), FaceLists.similar(all[2], all).names())
        assertEquals(emptyList<String>(), FaceLists.similar(all[5], all).names())
    }

    @Test fun `an update refreshes what is there and leaves deleted faces deleted`() {
        val bundled = listOf("Deleted", "New A", "New B", "Old")
        val latest = listOf("New B", "New A")
        // rebuilt faces only: a new face that the user already deleted does not come back either
        assertEquals(listOf("Old", "New A"), FaceLists.toCopy(bundled, setOf("Old", "New A", "Imported"), 14, 14, latest))
        assertEquals(listOf("Old", "New B", "New A"), FaceLists.toCopy(bundled, setOf("Old"), 13, 14, latest))
        assertEquals(bundled.toSet(), FaceLists.toCopy(bundled, setOf("Old"), 12, 14, latest).toSet())
        assertEquals(bundled.toSet(), FaceLists.toCopy(bundled, emptySet(), null, 14, latest).toSet())
    }
}
