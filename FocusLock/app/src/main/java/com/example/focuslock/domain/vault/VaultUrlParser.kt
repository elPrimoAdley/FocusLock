package com.example.focuslock.domain.vault

import java.net.URI

enum class VaultPlatform(val label: String, val packageName: String) {
    INSTAGRAM("Instagram", "com.instagram.android"),
    TWITTER_X("X / Twitter", "com.twitter.android")
}

data class ParsedVaultShare(
    val platform: VaultPlatform,
    val normalizedUrl: String,
    val postCode: String,
    val postType: String, // "p", "reel", "tv", "status"
    val extractedCaption: String?
)

object VaultUrlParser {

    const val MAX_CAPTION_LENGTH: Int = 2_000

    private val ALLOWED_IG_HOSTS = setOf(
        "instagram.com",
        "www.instagram.com",
        "instagr.am"
    )
    
    private val ALLOWED_TWITTER_HOSTS = setOf(
        "x.com",
        "www.x.com",
        "mobile.x.com",
        "twitter.com",
        "www.twitter.com",
        "mobile.twitter.com",
        "fxtwitter.com",
        "vxtwitter.com"
    )

    private val ALLOWED_IG_PATH_TYPES = setOf("p", "reel", "reels", "tv")
    private val POST_CODE_REGEX = Regex("^[A-Za-z0-9_-]{3,64}$")
    private val TWEET_ID_REGEX = Regex("^\\d{5,25}$")

    // Repère les candidats URL dans un texte brut partagé
    private val URL_TOKEN_REGEX = Regex("""https?://[^\s<>"]+""", RegexOption.IGNORE_CASE)

    /**
     * Extrait, valide et normalise le premier lien de publication valide présent dans [rawSharedText].
     * Retourne null si aucun lien valide n'est trouvé.
     */
    fun parseSharedText(rawSharedText: String): ParsedVaultShare? {
        if (rawSharedText.isBlank()) return null

        val matches = URL_TOKEN_REGEX.findAll(rawSharedText).toList()
        if (matches.isEmpty()) return null

        var chosenMatch: MatchResult? = null
        var parsedResult: ParsedVaultShare? = null

        for (match in matches) {
            val cleanCandidate = match.value.trimEnd('.', ',', ';', ')', ']', '!', '?')
            val validated = validateAndNormalizeUrl(cleanCandidate)
            if (validated != null) {
                chosenMatch = match
                parsedResult = validated
                break
            }
        }

        if (parsedResult == null || chosenMatch == null) return null

        // Supprime uniquement l'URL retenue du texte partagé pour produire la légende (extractedCaption)
        val rawBefore = rawSharedText.substring(0, chosenMatch.range.first)
        val rawAfter = rawSharedText.substring(chosenMatch.range.last + 1)
        val combinedCaption = (rawBefore + " " + rawAfter)
            .replace(Regex("""\s+"""), " ")
            .trim()

        val truncatedCaption = combinedCaption
            .takeIf { it.isNotEmpty() }
            ?.take(MAX_CAPTION_LENGTH)

        return parsedResult.copy(extractedCaption = truncatedCaption)
    }

    /**
     * Déduit la plateforme depuis une URL sauvegardée
     */
    fun detectPlatform(url: String): VaultPlatform? {
        val uri = runCatching { URI(url) }.getOrNull() ?: return null
        val host = uri.host?.lowercase() ?: return null
        return when (host) {
            in ALLOWED_IG_HOSTS -> VaultPlatform.INSTAGRAM
            in ALLOWED_TWITTER_HOSTS -> VaultPlatform.TWITTER_X
            else -> null
        }
    }

    /**
     * Valide une URL brute et retourne ParsedVaultShare (sans caption) ou null.
     */
    fun validateAndNormalizeUrl(candidateUrl: String): ParsedVaultShare? {
        val uri = runCatching { URI(candidateUrl) }.getOrNull() ?: return null

        // 1. Schéma strictly https
        if (!uri.scheme.equals("https", ignoreCase = true)) return null

        // 2. Interdiction de tout userInfo
        if (uri.rawUserInfo != null || uri.userInfo != null) return null

        val host = uri.host?.lowercase() ?: return null

        return when (host) {
            in ALLOWED_IG_HOSTS -> validateInstagram(uri)
            in ALLOWED_TWITTER_HOSTS -> validateTwitter(uri)
            else -> null
        }
    }

    private fun validateInstagram(uri: URI): ParsedVaultShare? {
        val pathSegments = (uri.path ?: "")
            .split('/')
            .filter { it.isNotBlank() }

        if (pathSegments.size < 2) return null

        val rawType = pathSegments[0].lowercase()
        if (rawType !in ALLOWED_IG_PATH_TYPES) return null

        val postCode = pathSegments[1]
        if (!POST_CODE_REGEX.matches(postCode)) return null

        val canonicalType = if (rawType == "reels") "reel" else rawType
        val normalizedUrl = "https://www.instagram.com/$canonicalType/$postCode"

        return ParsedVaultShare(
            platform = VaultPlatform.INSTAGRAM,
            normalizedUrl = normalizedUrl,
            postCode = postCode,
            postType = canonicalType,
            extractedCaption = null
        )
    }

    private fun validateTwitter(uri: URI): ParsedVaultShare? {
        val pathSegments = (uri.path ?: "")
            .split('/')
            .filter { it.isNotBlank() }

        // Expected formats: /{username}/status/{tweetId} OR /i/web/status/{tweetId}
        if (pathSegments.size < 3) return null
        
        // Find "status" segment
        val statusIndex = pathSegments.indexOf("status")
        if (statusIndex == -1 || statusIndex == pathSegments.size - 1) return null
        
        val username = pathSegments[statusIndex - 1]
        val tweetId = pathSegments[statusIndex + 1]
        
        if (!TWEET_ID_REGEX.matches(tweetId)) return null

        val normalizedUrl = "https://x.com/$username/status/$tweetId"

        return ParsedVaultShare(
            platform = VaultPlatform.TWITTER_X,
            normalizedUrl = normalizedUrl,
            postCode = tweetId,
            postType = "status",
            extractedCaption = null
        )
    }
}