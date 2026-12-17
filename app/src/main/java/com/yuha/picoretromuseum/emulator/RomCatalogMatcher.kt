package com.yuha.picoretromuseum.emulator

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.util.Log
import com.yuha.picoretromuseum.model.PlatformType
import java.io.File
import java.io.InputStream
import java.util.Locale
import java.util.zip.CRC32
import java.util.zip.ZipInputStream

/**
 * Offline ROM hardware & checksum matcher backed by:
 * 1. Bundled Chinese GBA `assets/catalog.sqlite` (3-tier: CRC32 -> 0xAC..0xAF game_code -> alias)
 * 2. Bundled 7-platform `assets/multi_platform_catalog.sqlite` (OpenVGDB + libretro FBNeo: 19,716 ROMs)
 */
object RomCatalogMatcher {
    private const val TAG = "RomCatalogMatcher"
    private const val GBA_DB_ASSET = "catalog.sqlite"
    private const val MULTI_DB_ASSET = "multi_platform_catalog.sqlite"

    private val NON_ALNUM = Regex("""[^a-z0-9\u4e00-\u9fff]+""")
    private val PAREN_BRACKET = Regex("""\([^)]*\)|\[[^\]]*]""")
    private val PS1_SERIAL_RE = Regex("""\b([A-Z]{3,4})[-_](\d{3})\.?(\d{2})\b""")
    private val PS1_DTL_RE = Regex("""\b(DTL[-_][A-Z]\d{4})\b""")
    private val CUE_FILE_RE = Regex("""FILE\s+"([^"]+)"""", RegexOption.IGNORE_CASE)

    data class RomFingerprint(
        val crc32Long: Long,
        val crc32Hex: String,
        val headerlessCrc32Hex: String? = null,
        val gbaGameCode: String? = null,
        val internalSerial: String? = null,
        val internalHeaderTitle: String? = null,
    )

    data class GbaHardwareMatch(
        val gameId: String,
        val hardwareSerial: String,
        val romCrc32: String,
    )

    data class MultiPlatformMatch(
        val title: String,
        val publisher: String?,
        val genre: String?,
        val releaseYear: Int,
        val description: String?,
        val hardwareSerial: String = "",
        val romCrc32: String = "",
    )

    private var gbaDb: SQLiteDatabase? = null
    private var multiDb: SQLiteDatabase? = null
    private val fingerprintCache = HashMap<String, RomFingerprint>()

    /** Extracts the 4-byte official Nintendo GBA Game Code at ROM header offset 0xAC..0xAF. */
    fun extractGbaHeaderGameCode(header: ByteArray, length: Int = header.size): String? {
        if (length < 0xB0) return null
        val sb = StringBuilder(4)
        for (i in 0xAC until 0xB0) {
            val b = header[i].toInt() and 0xFF
            if (b !in 0x30..0x39 && b !in 0x41..0x5A) return null
            sb.append(b.toChar())
        }
        return sb.toString()
    }

    /** Extracts PlayStation serial (e.g. SLUS-00594, SCPS-10001, DTL-S3035) from raw disc/header bytes. */
    fun extractPs1SerialFromBytes(bytes: ByteArray, length: Int = bytes.size): String? {
        if (length <= 0) return null
        val text = String(bytes, 0, length, Charsets.ISO_8859_1).uppercase(Locale.US)
        PS1_SERIAL_RE.find(text)?.let { m ->
            val prefix = m.groupValues[1]
            if (prefix in setOf("SLUS", "SCUS", "SLPS", "SCPS", "SLES", "SCES", "SLPM", "SCPM", "PAPX", "ESPM", "SIPS", "SCED", "SLKA")) {
                return "${prefix}-${m.groupValues[2]}${m.groupValues[3]}"
            }
        }
        PS1_DTL_RE.find(text)?.let { m ->
            return m.groupValues[1].replace('_', '-')
        }
        return null
    }

    /** Scans the first 2 MB of a PS1 disc image (.bin/.iso/.img/.pbp; resolves .cue -> .bin) for its internal serial. */
    fun extractPs1DiscSerial(file: File): String? {
        val targetFile = if (file.extension.equals("cue", ignoreCase = true)) {
            runCatching {
                val cueText = file.readText(Charsets.ISO_8859_1)
                val binName = CUE_FILE_RE.find(cueText)?.groupValues?.get(1)
                val candidate = if (binName != null) File(file.parentFile, binName) else null
                if (candidate != null && candidate.isFile && candidate.canRead()) candidate else file
            }.getOrDefault(file)
        } else {
            file
        }
        return runCatching {
            val maxScan = minOf(targetFile.length(), 2L * 1024L * 1024L).toInt()
            if (maxScan <= 0) return null
            val buf = ByteArray(maxScan)
            var offset = 0
            targetFile.inputStream().buffered().use { ins ->
                while (offset < maxScan) {
                    val n = ins.read(buf, offset, maxScan - offset)
                    if (n <= 0) break
                    offset += n
                }
            }
            extractPs1SerialFromBytes(buf, offset)
        }.getOrNull()
    }

    /** Extracts Sega Mega Drive / Genesis internal product code (0x180..0x18D) & internal title (0x150 / 0x120). */
    fun extractMdHeaderInfo(header: ByteArray, length: Int = header.size): Pair<String?, String?> {
        if (length < 0x190) return null to null
        val sysTag = String(header, 0x100, 16, Charsets.ISO_8859_1).uppercase(Locale.US)
        if ("SEGA" !in sysTag) return null to null
        val rawSerial = String(header, 0x180, 14, Charsets.ISO_8859_1).trim()
            .replace(Regex("""^(GM|AL|AI)\s+"""), "")
            .replace(Regex("""\s+-\d+$"""), "")
            .trim()
            .takeIf { it.length >= 4 }
        val overseas = readCleanAscii(header, 0x150, 48)
        val domestic = readCleanAscii(header, 0x120, 48)
        val title = overseas?.takeIf { it.length >= 3 } ?: domestic?.takeIf { it.length >= 3 }
        return rawSerial to title
    }

    /** Extracts Nintendo GB / GBC internal cartridge header title (0x134..0x143) & CGB 4-byte code (0x13F..0x142). */
    fun extractGbHeaderInfo(header: ByteArray, length: Int = header.size): Pair<String?, String?> {
        if (length < 0x148) return null to null
        // Verify Nintendo logo magic first 4 bytes at 0x104..0x107: CE ED 66 66
        val validLogo = (header[0x104].toInt() and 0xFF) == 0xCE &&
            (header[0x105].toInt() and 0xFF) == 0xED &&
            (header[0x106].toInt() and 0xFF) == 0x66 &&
            (header[0x107].toInt() and 0xFF) == 0x66
        if (!validLogo) return null to null
        val cgbFlag = header[0x143].toInt() and 0xFF
        val titleLen = if (cgbFlag == 0x80 || cgbFlag == 0xC0) 11 else 15
        val title = readCleanAscii(header, 0x134, titleLen)?.takeIf { it.length >= 2 }
        val mfgCode = if (cgbFlag == 0x80 || cgbFlag == 0xC0) {
            readCleanAscii(header, 0x13F, 4)?.takeIf { it.length == 4 && it.all { ch -> ch in 'A'..'Z' || ch in '0'..'9' } }
        } else {
            null
        }
        return mfgCode to title
    }

    /** Extracts Nintendo SFC / SNES internal LoROM (0x7FC0) or HiROM (0xFFC0) 21-byte title & 4-byte game code. */
    fun extractSfcHeaderInfo(header: ByteArray, length: Int = header.size, hasCopierHeader: Boolean = false): Pair<String?, String?> {
        val baseShift = if (hasCopierHeader) 0x200 else 0
        val candidates = listOf(0x7FC0 + baseShift, 0xFFC0 + baseShift)
        for (off in candidates) {
            if (length < off + 0x20) continue
            val comp = (header[off + 0x1C].toInt() and 0xFF) or ((header[off + 0x1D].toInt() and 0xFF) shl 8)
            val chk = (header[off + 0x1E].toInt() and 0xFF) or ((header[off + 0x1F].toInt() and 0xFF) shl 8)
            if ((comp xor chk) == 0xFFFF) {
                val title = readCleanAscii(header, off, 21)?.takeIf { it.length >= 3 }
                val gameCode = if (off >= 0x10) {
                    readCleanAscii(header, off - 0x0E, 4)?.takeIf { it.length == 4 && it.all { ch -> ch in 'A'..'Z' || ch in '0'..'9' } }
                } else {
                    null
                }
                if (title != null || gameCode != null) return gameCode to title
            }
        }
        return null to null
    }

    private fun readCleanAscii(bytes: ByteArray, offset: Int, len: Int): String? {
        if (offset < 0 || offset + len > bytes.size) return null
        val sb = StringBuilder(len)
        for (i in offset until offset + len) {
            val b = bytes[i].toInt() and 0xFF
            if (b == 0) break
            if (b in 0x20..0x7E) sb.append(b.toChar())
        }
        return sb.toString().trim().replace(Regex("""\s+"""), " ").takeIf { it.isNotEmpty() }
    }

    /** Computes full CRC32 + optional headerless CRC32 (FC iNES -16B / SFC copier -512B) + hardware header info in one streaming pass. */
    fun computeFingerprint(
        input: InputStream,
        readGbaHeader: Boolean,
        platform: PlatformType? = if (readGbaHeader) PlatformType.GBA else null,
        totalBytesHint: Long = -1L,
    ): RomFingerprint {
        val crcFull = CRC32()
        val crcHeaderless = CRC32()
        val buf = ByteArray(16 * 1024)
        val headerCaptureSize = when (platform) {
            PlatformType.SFC -> 0x10240 // covers both LoROM 0x7FC0 and HiROM 0xFFC0 + 0x200 copier header
            PlatformType.MD, PlatformType.GB, PlatformType.GBC -> 0x200
            PlatformType.GBA -> 0xC0
            else -> if (readGbaHeader) 0xC0 else 0x20
        }
        val header = ByteArray(headerCaptureSize)
        var headerFilled = 0
        var totalRead = 0L
        var skipBytes = -1 // resolved after reading first chunk

        while (true) {
            val n = input.read(buf)
            if (n <= 0) break
            crcFull.update(buf, 0, n)

            if (headerFilled < header.size) {
                val copyLen = minOf(n, header.size - headerFilled)
                System.arraycopy(buf, 0, header, headerFilled, copyLen)
                headerFilled += copyLen
            }

            if (skipBytes < 0 && headerFilled >= 4) {
                val isInes = header[0] == 'N'.code.toByte() && header[1] == 'E'.code.toByte() &&
                    header[2] == 'S'.code.toByte() && header[3] == 0x1A.toByte()
                skipBytes = when {
                    platform == PlatformType.FC && isInes -> 16
                    platform == PlatformType.SFC && totalBytesHint > 512L && (totalBytesHint % 1024L == 512L) -> 512
                    else -> 0
                }
            }

            if (skipBytes > 0) {
                val chunkStart = totalRead
                val chunkEnd = totalRead + n
                if (chunkEnd > skipBytes) {
                    val startInBuf = (skipBytes - chunkStart).coerceAtLeast(0L).toInt()
                    crcHeaderless.update(buf, startInBuf, n - startInBuf)
                }
            }
            totalRead += n
        }

        val valLong = crcFull.value
        val hex = String.format(Locale.US, "%08X", valLong)
        val headerlessHex = if (skipBytes > 0 && totalRead > skipBytes) {
            String.format(Locale.US, "%08X", crcHeaderless.value)
        } else {
            null
        }
        val gbaCode = if (readGbaHeader || platform == PlatformType.GBA) extractGbaHeaderGameCode(header, headerFilled) else null
        val (serial, hdrTitle) = when (platform) {
            PlatformType.GBA -> gbaCode to null
            PlatformType.MD -> extractMdHeaderInfo(header, headerFilled)
            PlatformType.GB, PlatformType.GBC -> extractGbHeaderInfo(header, headerFilled)
            PlatformType.SFC -> extractSfcHeaderInfo(header, headerFilled, hasCopierHeader = (skipBytes == 512))
            else -> null to null
        }
        return RomFingerprint(
            crc32Long = valLong,
            crc32Hex = hex,
            headerlessCrc32Hex = headerlessHex,
            gbaGameCode = gbaCode,
            internalSerial = serial,
            internalHeaderTitle = hdrTitle,
        )
    }

    fun fingerprintFile(
        file: File,
        zipEntryName: String?,
        readGbaHeader: Boolean,
        platform: PlatformType? = if (readGbaHeader) PlatformType.GBA else null,
    ): RomFingerprint? {
        val key = "${file.absolutePath}|${file.lastModified()}|${file.length()}|${zipEntryName ?: ""}|$readGbaHeader|${platform?.name ?: ""}"
        synchronized(fingerprintCache) {
            fingerprintCache[key]?.let { return it }
        }
        val fp = runCatching {
            if (zipEntryName == null) {
                file.inputStream().buffered().use { computeFingerprint(it, readGbaHeader, platform, file.length()) }
            } else {
                ZipInputStream(file.inputStream().buffered()).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        if (!entry.isDirectory && entry.name == zipEntryName) {
                            return@use computeFingerprint(zis, readGbaHeader, platform, entry.size)
                        }
                        entry = zis.nextEntry
                    }
                    null
                }
            }
        }.getOrNull() ?: return null

        synchronized(fingerprintCache) {
            if (fingerprintCache.size > 512) fingerprintCache.clear()
            fingerprintCache[key] = fp
        }
        return fp
    }

    /**
     * Hardware-first GBA identification against `assets/catalog.sqlite`:
     * 1. `game_code.code` (4-byte official Nintendo Game Code at 0xAC..0xAF) & `game_version.crc32`
     * 2. `alias.normalized_key` (fallback only when hardware header is absent)
     */
    fun identifyGbaHardware(context: Context, file: File, zipEntryName: String? = null): GbaHardwareMatch? {
        val db = openAssetDb(context, GBA_DB_ASSET, isGba = true) ?: return null
        val fp = fingerprintFile(file, zipEntryName, readGbaHeader = true, platform = PlatformType.GBA)

        if (fp != null) {
            // Tier 1: Exact CRC32 in game_version (covers official + Chinese translations)
            querySingleInt(db, "SELECT game_id FROM game_version WHERE crc32 = ? LIMIT 1", arrayOf(fp.crc32Long.toString()))
                ?.let { return GbaHardwareMatch("gba_$it", fp.gbaGameCode.orEmpty(), fp.crc32Hex) }

            // Tier 2: Official 4-byte GBA internal Game Code at 0xAC..0xAF (works even when renamed & translated!)
            fp.gbaGameCode?.let { code ->
                querySingleInt(db, "SELECT game_id FROM game_code WHERE code = ? LIMIT 1", arrayOf(code))
                    ?.let { return GbaHardwareMatch("gba_$it", code, fp.crc32Hex) }
            }
        }

        // Tier 3: Normalized filename lookup in 10,980-entry alias table (last resort)
        val rawStem = (zipEntryName?.substringAfterLast('/')?.substringBeforeLast('.') ?: file.nameWithoutExtension)
        val normKey = normalizeKey(rawStem)
        if (normKey.isNotEmpty()) {
            querySingleInt(db, "SELECT game_id FROM alias WHERE normalized_key = ? LIMIT 1", arrayOf(normKey))
                ?.let { return GbaHardwareMatch("gba_$it", fp?.gbaGameCode.orEmpty(), fp?.crc32Hex.orEmpty()) }
        }
        return null
    }

    fun identifyGbaGameId(context: Context, file: File, zipEntryName: String? = null): String? =
        identifyGbaHardware(context, file, zipEntryName)?.gameId

    /**
     * Hardware-first multi-platform ROM matcher against `assets/multi_platform_catalog.sqlite`:
     * - PS1: 1) Internal disc serial scanned from SYSTEM.CNF/header (first 2MB) -> 2) filename serial -> 3) filename stem
     * - FC/SFC/MD/GB/GBC: 1) Exact CRC32 -> 2) Headerless CRC32 (FC iNES / SFC copier) -> 3) Internal ROM header title -> 4) filename stem
     * - ARCADE: 1) Standard FBNeo zip short-name
     */
    fun identifyMultiPlatformRom(
        context: Context,
        platform: PlatformType,
        file: File,
        zipEntryName: String? = null,
    ): MultiPlatformMatch? {
        val db = openAssetDb(context, MULTI_DB_ASSET, isGba = false) ?: return null
        val platKey = platform.name

        // 1. Arcade (FBNeo): exact zip stem match (e.g. "mslug", "kof97", "sf2")
        if (platform == PlatformType.ARCADE) {
            val zipStem = file.nameWithoutExtension.lowercase(Locale.US).trim()
            queryMultiRow(
                db,
                "SELECT title, publisher, genre, release_year, description FROM rom_entry WHERE platform = ? AND rom_stem = ? LIMIT 1",
                arrayOf(platKey, zipStem),
            )?.let { return it.copy(hardwareSerial = zipStem) }
            return null
        }

        // 2. PS1: prioritize internal disc serial read directly from .bin/.iso/.cue (ignores renamed filenames!)
        if (platform == PlatformType.PS1) {
            val discSerial = extractPs1DiscSerial(file)
            if (discSerial != null) {
                queryMultiRow(
                    db,
                    "SELECT title, publisher, genre, release_year, description FROM rom_entry WHERE platform = ? AND serial = ? LIMIT 1",
                    arrayOf(platKey, discSerial),
                )?.let { return it.copy(hardwareSerial = discSerial) }
            }
            val filenameSerial = extractPs1SerialFromBytes(file.nameWithoutExtension.toByteArray(Charsets.ISO_8859_1))
            if (filenameSerial != null) {
                queryMultiRow(
                    db,
                    "SELECT title, publisher, genre, release_year, description FROM rom_entry WHERE platform = ? AND serial = ? LIMIT 1",
                    arrayOf(platKey, filenameSerial),
                )?.let { return it.copy(hardwareSerial = filenameSerial) }
            }
        }

        // 3. Cartridge consoles (FC/SFC/MD/GB/GBC): hardware CRC32 -> headerless CRC32 -> internal ROM header title
        var fp: RomFingerprint? = null
        if (platform != PlatformType.PS1 && file.length() <= 64L * 1024L * 1024L) {
            fp = fingerprintFile(file, zipEntryName, readGbaHeader = false, platform = platform)
            if (fp != null) {
                val hwSerial = fp.internalSerial.orEmpty()
                // 3a. Exact full-file CRC32
                queryMultiRow(
                    db,
                    "SELECT title, publisher, genre, release_year, description FROM rom_entry WHERE platform = ? AND crc32 = ? LIMIT 1",
                    arrayOf(platKey, fp.crc32Hex),
                )?.let { return it.copy(hardwareSerial = hwSerial, romCrc32 = fp.crc32Hex) }

                // 3b. Headerless CRC32 (FC 16-byte iNES header / SFC 512-byte copier header)
                fp.headerlessCrc32Hex?.let { noHdrCrc ->
                    queryMultiRow(
                        db,
                        "SELECT title, publisher, genre, release_year, description FROM rom_entry WHERE platform = ? AND crc32 = ? LIMIT 1",
                        arrayOf(platKey, noHdrCrc),
                    )?.let { return it.copy(hardwareSerial = hwSerial, romCrc32 = noHdrCrc) }
                }

                // 3c. Internal ROM header title (MD 0x150/0x120, SFC LoROM/HiROM, GB/GBC 0x134) — works even for translated/hacked renamed ROMs!
                fp.internalHeaderTitle?.let { hdrTitle ->
                    val hdrStem = normalizeAsciiStem(hdrTitle)
                    if (hdrStem.length >= 3) {
                        queryMultiRow(
                            db,
                            "SELECT title, publisher, genre, release_year, description FROM rom_entry WHERE platform = ? AND rom_stem = ? LIMIT 1",
                            arrayOf(platKey, hdrStem),
                        )?.let { return it.copy(hardwareSerial = hwSerial, romCrc32 = fp.crc32Hex) }
                        queryMultiRow(
                            db,
                            "SELECT title, publisher, genre, release_year, description FROM rom_entry WHERE platform = ? AND rom_stem LIKE ? ORDER BY LENGTH(rom_stem) ASC LIMIT 1",
                            arrayOf(platKey, "$hdrStem%"),
                        )?.let { return it.copy(hardwareSerial = hwSerial, romCrc32 = fp.crc32Hex) }
                    }
                }
            }
        }

        // 4. Last-resort normalized filename stem fallback
        val stem = normalizeAsciiStem(zipEntryName?.substringAfterLast('/')?.substringBeforeLast('.') ?: file.nameWithoutExtension)
        if (stem.length >= 2) {
            queryMultiRow(
                db,
                "SELECT title, publisher, genre, release_year, description FROM rom_entry WHERE platform = ? AND rom_stem = ? LIMIT 1",
                arrayOf(platKey, stem),
            )?.let { return it.copy(hardwareSerial = fp?.internalSerial.orEmpty(), romCrc32 = fp?.crc32Hex.orEmpty()) }
        }
        return null
    }

    /** Maps an English OpenVGDB/FBNeo genre label to one of our 15 built-in Genre Amiibo IDs. */
    fun mapGenreToCatalogId(rawGenre: String?): String {
        val g = rawGenre?.lowercase(Locale.US) ?: return "genre_1"
        return when {
            "rpg" in g || "role" in g -> "genre_5"
            "fight" in g -> "genre_6"
            "shoot" in g || "shmup" in g -> "genre_3"
            "beat" in g || "brawl" in g -> "genre_2"
            "sport" in g || "baseball" in g || "soccer" in g || "tennis" in g || "golf" in g -> "genre_4"
            "rac" in g || "driv" in g -> "genre_9"
            "puzzl" in g -> "genre_10"
            "sim" in g -> "genre_11"
            "adv" in g -> "genre_12"
            "rhythm" in g || "music" in g -> "genre_13"
            "tact" in g -> "genre_8"
            "strat" in g -> "genre_7"
            "board" in g || "card" in g || "chess" in g -> "genre_15"
            "casual" in g || "party" in g || "trivia" in g -> "genre_14"
            else -> "genre_1"
        }
    }

    /** Maps an English OpenVGDB/FBNeo publisher/developer name to one of our 23 canonical Publisher Amiibo IDs. */
    fun mapPublisherToCatalogId(rawPub: String?): String? {
        val p = rawPub?.lowercase(Locale.US)?.trim() ?: return null
        if (p.isEmpty()) return null
        val raw = when {
            "nintendo" in p || "hal lab" in p || "intelligent systems" in p || "game freak" in p || "camelot" in p -> "pub_nintendo"
            "sega" in p || "sonic team" in p -> "pub_sega"
            "capcom" in p -> "pub_capcom"
            "konami" in p -> "pub_konami"
            "square" in p || "enix" in p -> "pub_square_enix"
            "namco" in p -> "pub_namco"
            "snk" in p -> "pub_snk"
            "bandai" in p -> "pub_bandai"
            "koei" in p || "tecmo" in p -> "pub_koei"
            "atlus" in p -> "pub_atlus"
            "hudson" in p -> "pub_hudson"
            "taito" in p -> "pub_taito"
            "technos" in p -> "pub_technos"
            "igs" in p -> "pub_igs"
            "treasure" in p -> "pub_treasure"
            "sony" in p || "sce" in p || "naughty dog" in p || "polyphony" in p -> "pub_sce"
            "activision" in p || "neversoft" in p -> "pub_activision"
            "ubisoft" in p || "ubi soft" in p -> "pub_ubisoft"
            "thq" in p -> "pub_thq"
            "atari" in p || "midway" in p -> "pub_atari"
            "electronic arts" in p || "ea sports" in p || "ea games" in p -> "pub_ea"
            "banpresto" in p -> "pub_banpresto"
            "marvelous" in p || "natsume" in p -> "pub_marvelous"
            else -> return null
        }
        return com.yuha.picoretromuseum.repository.MuseumCatalogRepository.canonicalPublisherId(raw)
    }

    /** Maps an English/Chinese game title to one of our 58 canonical bespoke Series Amiibo IDs. */
    fun mapSeriesToCatalogId(title: String?): String? {
        val t = title?.lowercase(Locale.US) ?: return null
        val raw = when {
            "mario" in t || "yoshi" in t || "luigi" in t || "马里奥" in t || "马力欧" in t -> "series_1"
            "zelda" in t || "塞尔达" in t -> "series_2"
            "pokemon" in t || "pokémon" in t || "宝可梦" in t || "口袋妖怪" in t -> "series_3"
            "kirby" in t || "卡比" in t -> "series_4"
            "metroid" in t || "银河战士" in t || "密特罗德" in t -> "series_5"
            "castlevania" in t || "恶魔城" in t -> "series_6"
            "final fantasy" in t || "最终幻想" in t -> "series_7"
            "fire emblem" in t || "火焰纹章" in t || "火焰之纹章" in t -> "series_8"
            "mega man x" in t || "rockman x" in t -> "series_9"
            "mega man zero" in t || "rockman zero" in t -> "series_megaman_zero"
            "mega man" in t || "rockman" in t || "洛克人" in t -> "series_10"
            "street fighter" in t || "街霸" in t || "街头霸王" in t -> "series_11"
            "resident evil" in t || "biohazard" in t || "生化危机" in t -> "series_12"
            "contra" in t || "魂斗罗" in t -> "series_13"
            "dragon quest" in t || "dragon warrior" in t || "勇者斗恶龙" in t -> "series_14"
            "sonic" in t || "索尼克" in t -> "series_15"
            "king of fighters" in t || "拳皇" in t -> "series_16"
            "metal slug" in t || "合金弹头" in t -> "series_17"
            "metal gear" in t || "合金装备" in t -> "series_18"
            "super robot" in t || "机战" in t -> "series_19"
            "ace attorney" in t || "phoenix wright" in t || "逆转裁判" in t -> "series_20"
            "kunio" in t || "river city" in t || "热血" in t -> "series_21"
            "double dragon" in t || "双截龙" in t -> "series_22"
            "streets of rage" in t || "bare knuckle" in t || "怒之铁拳" in t -> "series_23"
            "wario" in t || "瓦里奥" in t || "瓦力欧" in t -> "series_24"
            "rhythm tengoku" in t || "rhythm heaven" in t || "节奏天国" in t -> "series_25"
            "tales of " in t || "传说" in t -> "series_26"
            "dragon ball" in t || "七龙珠" in t || "龙珠" in t -> "series_27"
            "ninja turtles" in t || "tmnt" in t || "忍者神龟" in t -> "series_28"
            "tetris" in t || "俄罗斯方块" in t -> "series_53"
            "bomberman" in t || "炸弹人" in t -> "series_bomberman"
            "yu-gi-oh" in t || "yugioh" in t || "游戏王" in t -> "series_yugioh"
            "pac-man" in t || "pacman" in t || "吃豆人" in t -> "series_pacman"
            "donkey kong" in t || "大金刚" in t -> "series_donkey_kong"
            "advance wars" in t || "高级战争" in t -> "series_advance_wars"
            "f-zero" in t -> "series_fzero"
            "golden sun" in t || "黄金太阳" in t -> "series_golden_sun"
            "harvest moon" in t || "牧场物语" in t -> "series_harvest_moon"
            "one piece" in t || "海贼王" in t -> "series_one_piece"
            "spider-man" in t || "spiderman" in t || "蜘蛛侠" in t -> "series_spiderman"
            "rayman" in t || "雷曼" in t -> "series_rayman"
            "crash bandicoot" in t || "crash team" in t || "古惑狼" in t -> "series_crash"
            // 16 Cross-Platform Legendary Series
            "mortal kombat" in t || "真人快打" in t -> "series_mortal_kombat"
            "fatal fury" in t || "garou" in t || "饿狼" in t -> "series_fatal_fury"
            "bubble bobble" in t || "puzzle bobble" in t || "bust-a-move" in t || "泡泡龙" in t -> "series_bubble_bobble"
            "phantasy star" in t || "梦幻之星" in t -> "series_phantasy_star"
            "tomb raider" in t || "古墓丽影" in t -> "series_tomb_raider"
            "samurai shodown" in t || "samurai spirits" in t || "侍魂" in t -> "series_samurai_shodown"
            "megami tensei" in t || "persona" in t || "女神转生" in t || "女神异闻录" in t -> "series_persona_smt"
            "gradius" in t || "salamander" in t || "life force" in t || "沙罗曼蛇" in t || "宇宙巡航" in t -> "series_gradius"
            "r-type" in t || "异形战机" in t -> "series_r_type"
            "dynasty warriors" in t || "sangokushi" in t || "romance of the three" in t || "三国志" in t || "三国无双" in t -> "series_sangokushi"
            "knights of the round" in t || "captain commando" in t || "cadillacs" in t || "punisher" in t || "warriors of fate" in t || "圆桌骑士" in t || "名将" in t || "恐龙快打" in t || "吞食天地" in t -> "series_capcom_beatemup"
            "shinobi" in t || "shadow dancer" in t -> "series_shinobi"
            "adventure island" in t || "冒险岛" in t || "wonder boy" in t -> "series_adventure_island"
            "ninja gaiden" in t || "忍者龙剑传" in t || "忍龙" in t -> "series_ninja_gaiden"
            "golden axe" in t || "战斧" in t -> "series_golden_axe"
            "tekken" in t || "铁拳" in t -> "series_tekken"
            else -> return null
        }
        return com.yuha.picoretromuseum.repository.MuseumCatalogRepository.canonicalSeriesId(raw)
    }

    private fun normalizeKey(raw: String): String {
        val stripped = PAREN_BRACKET.replace(raw.lowercase(Locale.US), " ")
        return NON_ALNUM.replace(stripped, "")
    }

    private fun normalizeAsciiStem(raw: String): String {
        val stripped = PAREN_BRACKET.replace(raw.lowercase(Locale.US), " ")
        return Regex("[^a-z0-9]+").replace(stripped, "")
    }

    private fun querySingleInt(db: SQLiteDatabase, sql: String, args: Array<String>): Int? =
        runCatching {
            db.rawQuery(sql, args).use { c ->
                if (c.moveToFirst()) c.getInt(0) else null
            }
        }.getOrNull()

    private fun queryMultiRow(db: SQLiteDatabase, sql: String, args: Array<String>): MultiPlatformMatch? =
        runCatching {
            db.rawQuery(sql, args).use { c ->
                if (c.moveToFirst()) {
                    MultiPlatformMatch(
                        title = c.getString(0) ?: return null,
                        publisher = c.getString(1),
                        genre = c.getString(2),
                        releaseYear = c.getInt(3),
                        description = c.getString(4),
                    )
                } else {
                    null
                }
            }
        }.getOrNull()

    @Synchronized
    private fun openAssetDb(context: Context, assetName: String, isGba: Boolean): SQLiteDatabase? {
        val existing = if (isGba) gbaDb else multiDb
        if (existing != null && existing.isOpen) return existing
        return runCatching {
            val outFile = File(context.cacheDir, "db_cache_$assetName")
            val assetSize = runCatching { context.assets.openFd(assetName).use { it.length } }.getOrDefault(-1L)
            if (!outFile.isFile || outFile.length() == 0L || (assetSize > 0L && outFile.length() != assetSize)) {
                context.assets.open(assetName).use { input ->
                    outFile.outputStream().use { output -> input.copyTo(output) }
                }
            }
            val opened = SQLiteDatabase.openDatabase(outFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
            if (isGba) gbaDb = opened else multiDb = opened
            opened
        }.onFailure { err ->
            Log.w(TAG, "Failed opening $assetName: ${err.message}")
        }.getOrNull()
    }
}
