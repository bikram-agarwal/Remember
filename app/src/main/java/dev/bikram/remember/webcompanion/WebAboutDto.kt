package dev.bikram.remember.webcompanion

import kotlinx.serialization.Serializable

/**
 * What the browser's About window takes from this build: the version and where each link goes. The words and
 * pictures are part of the page; the links are here so there is one place that knows them (the app's strings), and
 * so they follow the build the way the phone's About section does.
 */
@Serializable
data class WebAboutDto(
    /**
     * This build's version. Only a paired browser is told: the sign-in page shows the same window but needs nothing
     * that tells anyone on the network exactly which release this is. Null leaves it out of the JSON.
     */
    val version: String? = null,
    /** GitHub, F-Droid and Offline builds make "Star on GitHub" the filled button; the Play Store build, "Rate on Play Store". */
    val githubPrimary: Boolean,
    val playStoreUrl: String,
    val githubUrl: String,
    val authorUrl: String,
    val websiteUrl: String,
    val privacyUrl: String,
    val termsUrl: String,
    val filePipeUrl: String,
    /** Null on the Play Store build, whose About doesn't offer ObtainX. */
    val obtainXUrl: String? = null,
)

/**
 * The same choices as the phone's `AboutSection`, kept in one pure function so they can be tested. PARITY: if that
 * section changes which build shows what, change this with it.
 *
 * F-Droid's own `fdroid.app:` links mean nothing to a browser, so every non-Play build links the apps' web pages.
 */
internal fun webAboutDto(
    flavor: String,
    version: String,
    githubRepo: String,
    playStoreUrl: String,
    authorUrl: String,
    websiteUrl: String,
    privacyUrl: String,
    termsUrl: String,
    filePipeWebsiteUrl: String,
    filePipePlayStoreUrl: String,
    obtainXWebsiteUrl: String,
): WebAboutDto {
    val githubLike = flavor == "github" || flavor == "fdroid" || flavor == "offline"
    return WebAboutDto(
        version = version,
        githubPrimary = githubLike,
        playStoreUrl = playStoreUrl,
        githubUrl = "https://github.com/${githubRepo.trim()}",
        authorUrl = authorUrl,
        websiteUrl = websiteUrl,
        privacyUrl = privacyUrl,
        termsUrl = termsUrl,
        filePipeUrl = if (flavor == "playstore") filePipePlayStoreUrl.ifBlank { filePipeWebsiteUrl } else filePipeWebsiteUrl,
        obtainXUrl = if (githubLike) obtainXWebsiteUrl else null,
    )
}
