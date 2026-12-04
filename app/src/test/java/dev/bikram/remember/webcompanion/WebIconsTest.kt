package dev.bikram.remember.webcompanion

import dev.bikram.remember.R
import dev.bikram.remember.ui.edit.iconCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WebIconsTest {
    private val names: (Int) -> String = { resId -> if (resId == R.string.icon_picker_results_heading) "Matches" else "category $resId" }

    @Test
    fun `with no search the grid is the phone's catalog in its own categories`() {
        val listing = webIconListing("  ", names, keywords = emptyMap(), aliases = emptyMap())

        // The brand groups are named after the phone's "Brands" divider; the rest keep their own names.
        val expectedNames =
            iconCatalog.map { category ->
                val isBrand = category.icons.all { choice -> choice.drawableRes != null }
                if (isBrand) "${names(R.string.icon_picker_brand_separator)} · ${names(category.nameRes)}" else names(category.nameRes)
            }
        assertEquals(expectedNames, listing.categories.map { it.name })
        assertTrue("some groups are brands", expectedNames.any { it.startsWith(names(R.string.icon_picker_brand_separator)) })
        assertTrue("and some are not", expectedNames.any { !it.startsWith(names(R.string.icon_picker_brand_separator)) })
        assertEquals(iconCatalog.sumOf { category -> category.icons.size }, listing.categories.sumOf { it.icons.size })
        val all = listing.categories.flatMap { it.icons }
        assertTrue("symbols carry their ligature and no brand", all.filter { it.key.startsWith("symbol:") }.all { it.symbol != null && it.brand == null })
        assertTrue("brand images carry their name and no ligature", all.filter { it.key.startsWith("drawable:") }.all { it.symbol == null && it.brand == it.key.removePrefix("drawable:") })
        assertTrue("the catalog has brand images", all.any { it.brand == "ic_brand_netflix" })
        assertEquals("Netflix", all.first { it.brand == "ic_brand_netflix" }.label)
    }

    @Test
    fun `a search lists the matches in one category, ranked as the phone ranks them`() {
        val byName = webIconListing("netflix", names, emptyMap(), emptyMap())
        assertEquals(listOf("Matches"), byName.categories.map { it.name })
        val nameMatches = byName.categories.single().icons
        assertEquals("ic_brand_netflix", nameMatches.first().brand)

        // The phone's hand-written aliases find an icon its name never would.
        val byAlias = webIconListing("controller", names, emptyMap(), mapOf("sports_esports" to listOf("controller", "gamepad")))
        val aliasMatches = byAlias.categories.single().icons
        assertEquals("sports_esports", aliasMatches.first().symbol)
    }

    @Test
    fun `a search nothing matches lists no categories`() {
        assertTrue(webIconListing("zzzzqqqq", names, emptyMap(), emptyMap()).categories.isEmpty())
    }

    @Test
    fun `no icon given keeps the note's, an empty one removes it`() {
        assertEquals(WebIconKey("emoji:🎉"), resolveWebIconKey(null, "emoji:🎉"))
        assertEquals(WebIconKey(null), resolveWebIconKey(null, null))
        assertEquals(WebIconKey(null), resolveWebIconKey("", "emoji:🎉"))
    }

    @Test
    fun `one emoji is accepted, however many code points it has`() {
        listOf("🙂", "🇮🇳", "👨‍👩‍👧‍👦", "👍🏽").forEach { emoji ->
            assertEquals(emoji, WebIconKey("emoji:$emoji"), resolveWebIconKey("emoji:$emoji", null))
        }
    }

    @Test
    fun `anything but exactly one emoji is refused`() {
        listOf("emoji:", "emoji: ", "emoji:🙂🙂", "emoji:🙂 ", "emoji: 🙂", "emoji:ab", "emoji:" + "🙂".repeat(40)).forEach { icon ->
            assertNull(icon, resolveWebIconKey(icon, null))
        }
    }

    @Test
    fun `symbols of the phone's catalog are accepted in either style`() {
        listOf("symbol:note", "symbol_filled:note", "symbol_outlined:note").forEach { icon ->
            assertEquals(icon, WebIconKey(icon), resolveWebIconKey(icon, null))
        }
        // A key from before the catalog was renamed is stored under its new name, as the phone reads it.
        assertEquals(WebIconKey("symbol:house"), resolveWebIconKey("symbol:home", null))
        assertNull(resolveWebIconKey("symbol:not_a_real_symbol", null))
        assertNull(resolveWebIconKey("symbol_filled:", null))
    }

    @Test
    fun `only brand images of the phone's catalog are accepted`() {
        assertNotNull(resolveWebIconKey("drawable:ic_brand_netflix", null))
        assertNull(resolveWebIconKey("drawable:ic_launcher_foreground", null))
        assertNull(resolveWebIconKey("drawable:", null))
        assertNull(resolveWebIconKey("drawable:../fonts/material_symbols_rounded", null))
    }

    @Test
    fun `other kinds of key are refused`() {
        listOf("feed", "javascript:alert(1)", "https://example.com/x.png", "data:image/png;base64,AAAA", " emoji:🙂").forEach { icon ->
            assertNull(icon, resolveWebIconKey(icon, null))
        }
    }
}
