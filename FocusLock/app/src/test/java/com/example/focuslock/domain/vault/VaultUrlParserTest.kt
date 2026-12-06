package com.example.focuslock.domain.vault

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class VaultUrlParserTest {

    @Test
    fun `parseSharedText ignores text without urls`() {
        val result = VaultUrlParser.parseSharedText("Salut, regarde ce post génial !")
        assertNull(result)
    }

    @Test
    fun `parseSharedText extracts and normalizes valid Instagram URL and keeps caption`() {
        val raw = "Voici une super vidéo : https://www.instagram.com/reel/C-xyz123/?igsh=abcd Tu vas adorer."
        val result = VaultUrlParser.parseSharedText(raw)

        assertNotNull(result)
        assertEquals("https://www.instagram.com/reel/C-xyz123", result!!.normalizedUrl)
        assertEquals("C-xyz123", result.postCode)
        assertEquals("reel", result.postType)
        assertEquals(VaultPlatform.INSTAGRAM, result.platform)
        assertEquals("Voici une super vidéo : Tu vas adorer.", result.extractedCaption)
    }

    @Test
    fun `parseSharedText normalizes reels to reel`() {
        val raw = "https://instagram.com/reels/XYZ789"
        val result = VaultUrlParser.parseSharedText(raw)

        assertNotNull(result)
        assertEquals("https://www.instagram.com/reel/XYZ789", result!!.normalizedUrl)
        assertEquals("XYZ789", result.postCode)
        assertEquals("reel", result.postType)
    }

    @Test
    fun `parseSharedText ignores invalid hosts like evilinstagram`() {
        val raw = "https://evilinstagram.com/p/12345"
        val result = VaultUrlParser.parseSharedText(raw)
        assertNull(result)
    }

    @Test
    fun `parseSharedText extracts and normalizes valid Twitter URL`() {
        val raw = "Regarde ce tweet : https://twitter.com/elonmusk/status/1700000000000000000?s=20 c'est fou."
        val result = VaultUrlParser.parseSharedText(raw)

        assertNotNull(result)
        assertEquals("https://x.com/elonmusk/status/1700000000000000000", result!!.normalizedUrl)
        assertEquals("1700000000000000000", result.postCode)
        assertEquals("status", result.postType)
        assertEquals(VaultPlatform.TWITTER_X, result.platform)
        assertEquals("Regarde ce tweet : c'est fou.", result.extractedCaption)
    }
    
    @Test
    fun `parseSharedText supports x com host`() {
        val raw = "https://x.com/MKBHD/status/123456789012345"
        val result = VaultUrlParser.parseSharedText(raw)

        assertNotNull(result)
        assertEquals("https://x.com/MKBHD/status/123456789012345", result!!.normalizedUrl)
        assertEquals(VaultPlatform.TWITTER_X, result.platform)
    }

    @Test
    fun `detectPlatform correctly identifies hosts`() {
        assertEquals(VaultPlatform.INSTAGRAM, VaultUrlParser.detectPlatform("https://instagram.com/p/123"))
        assertEquals(VaultPlatform.INSTAGRAM, VaultUrlParser.detectPlatform("https://www.instagram.com/reel/123"))
        assertEquals(VaultPlatform.TWITTER_X, VaultUrlParser.detectPlatform("https://x.com/elonmusk/status/123"))
        assertEquals(VaultPlatform.TWITTER_X, VaultUrlParser.detectPlatform("https://twitter.com/abc/status/456"))
        assertNull(VaultUrlParser.detectPlatform("https://youtube.com/watch?v=123"))
    }
}
