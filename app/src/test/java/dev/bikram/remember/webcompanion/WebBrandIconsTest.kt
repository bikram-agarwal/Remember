package dev.bikram.remember.webcompanion

import androidx.compose.ui.graphics.vector.PathNode
import androidx.compose.ui.graphics.vector.PathParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The brand images are drawn from Compose's reading of their vectors (see [WebBrandIcons]); these check that reading on the
 * very shape that left 23 of them blank under the system's: an arc written with its flags run into the next number.
 */
class WebBrandIconsTest {
    private fun nodes(pathData: String): List<PathNode> = PathParser().parsePathString(pathData).toNodes()

    @Test
    fun `an arc written with its flags run together is read as two flags and two numbers`() {
        val arc = nodes("M0 0a5 5 0 000 5").filterIsInstance<PathNode.RelativeArcTo>().single()

        assertEquals(5f, arc.horizontalEllipseRadius, 0f)
        assertEquals(5f, arc.verticalEllipseRadius, 0f)
        assertFalse(arc.isMoreThanHalf)
        assertFalse(arc.isPositiveArc)
        assertEquals(0f, arc.arcStartDx, 0f)
        assertEquals(5f, arc.arcStartDy, 0f)
    }

    @Test
    fun `the same arc written with separators reads the same`() {
        assertEquals(nodes("M0 0a5 5 0 000 5"), nodes("M0 0a5 5 0 0 0 0 5"))
        assertEquals(nodes("M0 0a5 5 0 1 1 3 4"), nodes("M0 0a5 5 0 113 4"))
    }

    @Test
    fun `every bundled brand vector reads into a shape with only real numbers`() {
        val vectors =
            File("src/main/res")
                .walk()
                .filter { file -> file.isFile && file.name.startsWith("ic_brand_") && file.extension == "xml" }
                .map { file -> file to file.readText() }
                .filter { (_, text) -> "<vector" in text }
                .toList()
        assertTrue("found the brand vectors", vectors.size > 20)

        vectors.forEach { (file, text) ->
            val paths = PATH_DATA.findAll(text).map { match -> match.groupValues[1] }.toList()
            assertTrue("${file.name} has a path", paths.isNotEmpty())
            paths.forEach { pathData ->
                val read = nodes(pathData)
                assertTrue("${file.name} reads into a shape", read.isNotEmpty())
                assertTrue("${file.name} starts by moving to a point", read.first() is PathNode.MoveTo || read.first() is PathNode.RelativeMoveTo)
                read.filterIsInstance<PathNode.ArcTo>().forEach { arc ->
                    assertTrue("${file.name} has an arc ending somewhere real", arc.arcStartX.isFinite() && arc.arcStartY.isFinite())
                }
                read.filterIsInstance<PathNode.RelativeArcTo>().forEach { arc ->
                    assertTrue("${file.name} has an arc ending somewhere real", arc.arcStartDx.isFinite() && arc.arcStartDy.isFinite())
                }
            }
        }
    }

    private companion object {
        val PATH_DATA = Regex("""android:pathData="([^"]*)"""")
    }
}
