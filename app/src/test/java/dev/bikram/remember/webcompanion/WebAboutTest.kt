package dev.bikram.remember.webcompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WebAboutTest {
    private fun about(flavor: String) =
        webAboutDto(
            flavor = flavor,
            version = "3.2.1",
            githubRepo = " someone/Remember ",
            playStoreUrl = "https://play.example/remember",
            authorUrl = "https://author.example/",
            websiteUrl = "https://site.example/",
            privacyUrl = "https://site.example/privacy/",
            termsUrl = "https://site.example/terms/",
            filePipeWebsiteUrl = "https://site.example/filepipe",
            filePipePlayStoreUrl = "https://play.example/filepipe",
            obtainXWebsiteUrl = "https://site.example/obtainx",
        )

    @Test
    fun `GitHub, F-Droid and Offline builds star GitHub first and offer ObtainX`() {
        listOf("github", "fdroid", "offline").forEach { flavor ->
            val dto = about(flavor)
            assertTrue(flavor, dto.githubPrimary)
            assertEquals(flavor, "https://site.example/obtainx", dto.obtainXUrl)
            assertEquals(flavor, "https://site.example/filepipe", dto.filePipeUrl)
        }
    }

    @Test
    fun `the Play Store build rates first, links FilePipe's store page and leaves ObtainX out`() {
        val dto = about("playstore")
        assertFalse(dto.githubPrimary)
        assertNull(dto.obtainXUrl)
        assertEquals("https://play.example/filepipe", dto.filePipeUrl)
    }

    @Test
    fun `a Play Store build without a FilePipe store link falls back to its web page`() {
        val dto =
            webAboutDto("playstore", "1", "a/b", "", "", "", "", "", "https://site.example/filepipe", "", "")
        assertEquals("https://site.example/filepipe", dto.filePipeUrl)
    }

    @Test
    fun `the version, repository and the other links are passed through`() {
        val dto = about("github")
        assertEquals("3.2.1", dto.version)
        assertEquals("https://github.com/someone/Remember", dto.githubUrl)
        assertEquals("https://play.example/remember", dto.playStoreUrl)
        assertEquals("https://author.example/", dto.authorUrl)
        assertEquals("https://site.example/", dto.websiteUrl)
        assertEquals("https://site.example/privacy/", dto.privacyUrl)
        assertEquals("https://site.example/terms/", dto.termsUrl)
    }
}
