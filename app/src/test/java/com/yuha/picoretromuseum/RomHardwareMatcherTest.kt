package com.yuha.picoretromuseum

import com.yuha.picoretromuseum.emulator.RomCatalogMatcher
import com.yuha.picoretromuseum.model.PlatformType
import java.io.ByteArrayInputStream
import java.util.zip.CRC32
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class RomHardwareMatcherTest {

    @Test
    fun extractsPs1InternalSerialFromDiscSystemCnfBytes() {
        val fakeDisc = "....BOOT = cdrom:\\SLUS_005.94;1\r\nTCB = 4\r\n".toByteArray(Charsets.ISO_8859_1)
        assertEquals("SLUS-00594", RomCatalogMatcher.extractPs1SerialFromBytes(fakeDisc))

        val jpDisc = "BOOT=cdrom:\\SCPS_100.01;1".toByteArray(Charsets.ISO_8859_1)
        assertEquals("SCPS-10001", RomCatalogMatcher.extractPs1SerialFromBytes(jpDisc))
    }

    @Test
    fun computesFcHeaderlessCrc32WhenInesHeaderPresent() {
        val header = ByteArray(16)
        header[0] = 'N'.code.toByte()
        header[1] = 'E'.code.toByte()
        header[2] = 'S'.code.toByte()
        header[3] = 0x1A.toByte()
        val payload = ByteArray(256) { (it * 7).toByte() }
        val full = header + payload

        val expectedPayloadCrc = CRC32().apply { update(payload) }.value
        val expectedHex = String.format("%08X", expectedPayloadCrc)

        val fp = RomCatalogMatcher.computeFingerprint(ByteArrayInputStream(full), readGbaHeader = false, platform = PlatformType.FC)
        assertEquals(expectedHex, fp.headerlessCrc32Hex)
    }

    @Test
    fun extractsMdSegaHeaderSerialAndTitle() {
        val rom = ByteArray(0x200)
        "SEGA MEGA DRIVE ".toByteArray(Charsets.ISO_8859_1).copyInto(rom, 0x100)
        "SONIC THE HEDGEHOG 2".toByteArray(Charsets.ISO_8859_1).copyInto(rom, 0x150)
        "GM 00001051-00".toByteArray(Charsets.ISO_8859_1).copyInto(rom, 0x180)

        val (serial, title) = RomCatalogMatcher.extractMdHeaderInfo(rom)
        assertNotNull(serial)
        assertEquals("SONIC THE HEDGEHOG 2", title)
    }

    @Test
    fun extractsGbHeaderTitleAndCgbCode() {
        val rom = ByteArray(0x160)
        rom[0x104] = 0xCE.toByte()
        rom[0x105] = 0xED.toByte()
        rom[0x106] = 0x66.toByte()
        rom[0x107] = 0x66.toByte()
        "POKEMON CRYS".toByteArray(Charsets.ISO_8859_1).copyInto(rom, 0x134)
        "BYTE".toByteArray(Charsets.ISO_8859_1).copyInto(rom, 0x13F)
        rom[0x143] = 0xC0.toByte()

        val (code, title) = RomCatalogMatcher.extractGbHeaderInfo(rom)
        assertEquals("BYTE", code)
        assertEquals("POKEMON CRY", title)
    }

    @Test
    fun extractsSfcLoRomInternalTitleAndGameCode() {
        val rom = ByteArray(0x8000)
        "SNS1".toByteArray(Charsets.ISO_8859_1).copyInto(rom, 0x7FC0 - 0x0E)
        "SUPER MARIO WORLD    ".toByteArray(Charsets.ISO_8859_1).copyInto(rom, 0x7FC0)
        // Checksum 0x1234, complement 0xEDCB -> 0x1234 xor 0xEDCB == 0xFFFF
        rom[0x7FC0 + 0x1C] = 0xCB.toByte()
        rom[0x7FC0 + 0x1D] = 0xED.toByte()
        rom[0x7FC0 + 0x1E] = 0x34.toByte()
        rom[0x7FC0 + 0x1F] = 0x12.toByte()

        val (code, title) = RomCatalogMatcher.extractSfcHeaderInfo(rom)
        assertEquals("SNS1", code)
        assertEquals("SUPER MARIO WORLD", title)
    }
}
