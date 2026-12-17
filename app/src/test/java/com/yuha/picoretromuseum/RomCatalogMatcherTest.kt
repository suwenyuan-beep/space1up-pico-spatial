package com.yuha.picoretromuseum

import com.yuha.picoretromuseum.emulator.RomCatalogMatcher
import java.io.ByteArrayInputStream
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RomCatalogMatcherTest {

    @Test
    fun extractsOfficial4ByteGbaGameCodeAtOffset0xAC() {
        val rom = ByteArray(0x100) { 0 }
        "BPEE".toByteArray(Charsets.US_ASCII).copyInto(rom, destinationOffset = 0xAC)
        assertEquals("BPEE", RomCatalogMatcher.extractGbaHeaderGameCode(rom))

        val fp = RomCatalogMatcher.computeFingerprint(ByteArrayInputStream(rom), readGbaHeader = true)
        assertEquals("BPEE", fp.gbaGameCode)
        assertEquals(8, fp.crc32Hex.length)
        assertTrue(fp.crc32Long > 0L)
    }

    @Test
    fun rejectsTruncatedOrInvalidGbaHeaderCode() {
        assertNull(RomCatalogMatcher.extractGbaHeaderGameCode(ByteArray(0x50)))
        val bad = ByteArray(0xC0) { 0 }
        assertNull(RomCatalogMatcher.extractGbaHeaderGameCode(bad))
    }

    @Test
    fun mapsMultiPlatformGenresToBuiltInGenreAmiiboIds() {
        assertEquals("genre_5", RomCatalogMatcher.mapGenreToCatalogId("Role-Playing"))
        assertEquals("genre_6", RomCatalogMatcher.mapGenreToCatalogId("Fighting"))
        assertEquals("genre_9", RomCatalogMatcher.mapGenreToCatalogId("Racing"))
        assertEquals("genre_10", RomCatalogMatcher.mapGenreToCatalogId("Puzzle"))
        assertEquals("genre_1", RomCatalogMatcher.mapGenreToCatalogId("Platformer"))
    }

    @Test
    fun bothGbaAndMultiPlatformSqliteDatabasesAreBundled() {
        val assetsDir = listOf(File("src/main/assets"), File("app/src/main/assets")).first { it.isDirectory }
        val gbaDb = File(assetsDir, "catalog.sqlite")
        val multiDb = File(assetsDir, "multi_platform_catalog.sqlite")
        assertTrue("Missing GBA catalog.sqlite", gbaDb.isFile && gbaDb.length() > 1_000_000L)
        assertTrue("Missing multi_platform_catalog.sqlite", multiDb.isFile && multiDb.length() > 1_000_000L)
        val header = multiDb.inputStream().use { s -> ByteArray(16).also { s.read(it) } }
        assertEquals("SQLite format 3\u0000", String(header, Charsets.US_ASCII))
    }
}
