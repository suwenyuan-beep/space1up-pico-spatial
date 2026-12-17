package com.yuha.picoretromuseum.emulator

import android.content.Context
import android.os.Build
import android.os.Environment
import android.util.Log
import com.yuha.picoretromuseum.model.PlatformType
import com.yuha.picoretromuseum.model.RetroGame
import java.io.File
import java.util.Locale
import java.util.zip.ZipInputStream
import kotlin.math.abs

/**
 * Resolves a local playable ROM file for a catalog [RetroGame] across:
 * 1. App-scoped external files dir (`/sdcard/Android/data/<pkg>/files/roms`)
 * 2. User-configured ROM directory (e.g. `/sdcard/PicoRetroMuseum/roms`)
 * 3. Optional bundled `assets/roms/` extracted to cache
 */
object RomResolver {
    private const val TAG = "RetroEmulator"
    @Volatile
    private var lastDemoRomName: String? = null

    /**
     * Picks the next demo ROM filename randomly from [candidates], guaranteeing it is never
     * the same as [previousName] whenever more than one candidate exists.
     */
    internal fun pickNextDemoRomName(
        candidates: List<String>,
        previousName: String?,
        random: kotlin.random.Random = kotlin.random.Random.Default,
    ): String {
        require(candidates.isNotEmpty()) { "Demo ROM candidates must not be empty" }
        val pool = if (previousName != null && candidates.size > 1) {
            candidates.filterNot { it == previousName }.ifEmpty { candidates }
        } else {
            candidates
        }
        return pool[random.nextInt(pool.size)]
    }
    private val PAREN_OR_BRACKET = Regex("""\([^)]*\)|\[[^\]]*]""")
    private val NON_ALNUM = Regex("""[^a-z0-9\u4e00-\u9fff]+""")

    data class ResolvedDemoRom(
        val file: File,
        val platform: PlatformType,
    )

    fun resolve(
        context: Context,
        game: RetroGame,
        spec: LibretroCoreSpec,
        configuredRomDir: String?,
        includeBundledAssets: Boolean = false,
    ): File? {
        ensureAppRomSubdirs(context, spec)

        val roots = buildList<File> {
            downloadRomsDir()?.let { add(it) }
            configuredRomDir?.trim()?.takeIf { it.isNotEmpty() }?.let { add(File(it)) }
            context.getExternalFilesDir("roms")?.let { add(it) }
            if (includeBundledAssets) {
                extractAssetRoms(context)?.let { add(it) }
            }
        }.distinctBy { runCatching { it.canonicalPath }.getOrDefault(it.absolutePath) }

        val candidates = mutableListOf<RomCandidate>()
        for (root in roots) {
            if (!root.exists() || !root.isDirectory) continue

            // Prefer platform subdirectories (e.g. nes/, fc/, gba/) first, then root directory
            val dirsToScan = buildList {
                spec.folderAliases.forEach { alias ->
                    val sub = File(root, alias)
                    if (sub.isDirectory) add(sub to true)
                }
                add(root to false)
            }

            for ((dir, isPlatformSpecificDir) in dirsToScan) {
                val files = dir.listFiles().orEmpty()
                for (file in files) {
                    if (!file.isFile || !file.canRead()) continue
                    val ext = file.extension.lowercase(Locale.US)
                    if (ext in spec.extensions) {
                        candidates += RomCandidate(file, file.nameWithoutExtension, isPlatformSpecificDir, isZip = false)
                    } else if (ext == "zip" && spec.platform != PlatformType.ARCADE) {
                        findMatchingZipEntryName(file, spec.extensions)?.let { entryName ->
                            val stem = entryName.substringAfterLast('/').substringBeforeLast('.')
                            candidates += RomCandidate(file, stem, isPlatformSpecificDir, isZip = true, zipEntryName = entryName)
                        }
                    }
                }
            }
        }

        if (candidates.isEmpty()) {
            Log.i(TAG, "No ${spec.platform.shortCode} ROM found for ${game.id}; using demo fallback")
            return null
        }

        val chosen = pickBestMatch(game, candidates)
        val resolvedFile = if (chosen.isZip) {
            extractZipEntry(context, chosen.file, chosen.zipEntryName!!)
        } else {
            chosen.file
        }

        if (resolvedFile != null) {
            Log.i(TAG, "Resolved ROM for ${game.id} (${game.title}) -> ${resolvedFile.absolutePath}")
        }
        return resolvedFile
    }

    /**
     * Exact hardware-verified GBA ROM lookup for Demo Mode real-ROM-first launching:
     * scans `Download/roms/gba/` (and configured ROM dir) and matches each `.gba`/`.zip` via
     * `catalog.sqlite` (CRC32 -> 0xAC..0xAF game_code -> alias). Returns the exact real ROM only
     * when it matches [game.id]; never falls back to an unrelated ROM.
     */
    fun resolveExactGbaByCatalog(
        context: Context,
        game: RetroGame,
        configuredRomDir: String?,
    ): File? {
        if (game.platform != PlatformType.GBA) return null
        val gbaSpec = CoreRegistry.specFor(PlatformType.GBA) ?: return null
        val roots = buildList<File> {
            downloadRomsDir()?.let { add(it) }
            configuredRomDir?.trim()?.takeIf { it.isNotEmpty() }?.let { add(File(it)) }
            context.getExternalFilesDir("roms")?.let { add(it) }
        }.distinctBy { runCatching { it.canonicalPath }.getOrDefault(it.absolutePath) }

        for (root in roots) {
            if (!root.exists() || !root.isDirectory) continue
            val dirs = buildList {
                gbaSpec.folderAliases.forEach { alias ->
                    val sub = File(root, alias)
                    if (sub.isDirectory) add(sub)
                }
                add(root)
            }
            for (dir in dirs) {
                val files = dir.listFiles().orEmpty()
                for (file in files) {
                    if (!file.isFile || !file.canRead()) continue
                    val ext = file.extension.lowercase(Locale.US)
                    val zipEntry = when (ext) {
                        "gba" -> null
                        "zip" -> findMatchingZipEntryName(file, gbaSpec.extensions) ?: continue
                        else -> continue
                    }
                    val identifiedId = RomCatalogMatcher.identifyGbaGameId(context, file, zipEntry)
                    if (identifiedId == game.id) {
                        val out = if (zipEntry != null) extractZipEntry(context, file, zipEntry) else file
                        if (out != null) {
                            Log.i(TAG, "Demo Mode exact hardware match for ${game.id} (${game.title}) -> ${out.absolutePath}")
                            return out
                        }
                    }
                }
            }
        }
        return null
    }

    private fun ensureAppRomSubdirs(context: Context, spec: LibretroCoreSpec) {
        val base = context.getExternalFilesDir("roms") ?: return
        runCatching {
            if (!base.exists()) base.mkdirs()
            spec.folderAliases.firstOrNull()?.let { primary ->
                val sub = File(base, primary)
                if (!sub.exists()) sub.mkdirs()
            }
        }
    }

    private fun pickBestMatch(game: RetroGame, candidates: List<RomCandidate>): RomCandidate {
        val targetKeys = listOf(game.id, game.englishTitle, game.title)
            .map { normalize(it) }
            .filter { it.isNotEmpty() }

        // 1. Exact normalized stem match
        for (key in targetKeys) {
            candidates.firstOrNull { normalize(it.stem) == key || normalize(it.file.nameWithoutExtension) == key }
                ?.let { return it }
        }

        // 2. Normalized key contained in ROM filename/stem (handles Chinese titles + version tags)
        for (key in targetKeys) {
            if (key.length < 2) continue
            candidates.firstOrNull {
                normalize(it.stem).contains(key) || normalize(it.file.nameWithoutExtension).contains(key)
            }?.let { return it }
        }

        // 3. English token overlap match
        val tokens = tokenize(game.englishTitle)
        if (tokens.isNotEmpty()) {
            candidates.firstOrNull { candidate ->
                val stemNorm = normalize(candidate.stem)
                tokens.all { token -> stemNorm.contains(token) }
            }?.let { return it }
        }

        // 3. Fallback: first platform-specific ROM (or first valid ROM) for quick bring-up testing
        return candidates.firstOrNull { it.isPlatformSpecificDir } ?: candidates.first()
    }

    private fun normalize(raw: String): String {
        val withoutTags = PAREN_OR_BRACKET.replace(raw.lowercase(Locale.US), " ")
        return NON_ALNUM.replace(withoutTags, "")
    }

    private fun tokenize(raw: String): List<String> {
        val cleaned = PAREN_OR_BRACKET.replace(raw.lowercase(Locale.US), " ")
        return cleaned.split(NON_ALNUM).filter { it.length >= 2 }
    }

    private fun findMatchingZipEntryName(zipFile: File, allowedExts: Set<String>): String? =
        runCatching {
            ZipInputStream(zipFile.inputStream().buffered()).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory) {
                        val ext = entry.name.substringAfterLast('.', "").lowercase(Locale.US)
                        if (ext in allowedExts) return entry.name
                    }
                    entry = zis.nextEntry
                }
            }
            null
        }.getOrNull()

    private fun extractZipEntry(context: Context, zipFile: File, entryName: String): File? =
        runCatching {
            val outDir = File(context.cacheDir, "unzipped_roms").apply { mkdirs() }
            val safeEntryName = entryName.substringAfterLast('/').replace(Regex("[^A-Za-z0-9_.-]"), "_")
            val outFile = File(outDir, "${zipFile.nameWithoutExtension}_$safeEntryName")
            if (outFile.isFile && outFile.lastModified() >= zipFile.lastModified() && outFile.length() > 0) {
                return outFile
            }
            ZipInputStream(zipFile.inputStream().buffered()).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (entry.name == entryName) {
                        outFile.outputStream().buffered().use { out ->
                            zis.copyTo(out)
                        }
                        return outFile
                    }
                    entry = zis.nextEntry
                }
            }
            null
        }.onFailure { err ->
            Log.e(TAG, "Failed extracting ROM from ${zipFile.name}", err)
        }.getOrNull()

    /**
     * Demo Mode resolver: maps ANY catalog card deterministically to one of the bundled
     * legally-free open-source GBA/GBC ROMs in `assets/roms/demo/` so every card is 100% playable.
     */
    fun resolveForDemoMode(context: Context, game: RetroGame): ResolvedDemoRom? {
        val demoDir = extractAssetDemoRoms(context) ?: return null
        val allDemoFiles = demoDir.listFiles()
            .orEmpty()
            .filter { it.isFile && it.length() > 0L }
            .sortedBy { it.name.lowercase(Locale.US) }
        if (allDemoFiles.isEmpty()) return null

        val preferred = when (game.platform) {
            PlatformType.FC -> allDemoFiles.filter { it.extension.equals("nes", ignoreCase = true) }
            PlatformType.SFC -> allDemoFiles.filter { it.extension.equals("sfc", ignoreCase = true) || it.extension.equals("smc", ignoreCase = true) }
            PlatformType.MD -> allDemoFiles.filter { it.extension.equals("bin", ignoreCase = true) || it.extension.equals("md", ignoreCase = true) }
            PlatformType.GB -> allDemoFiles.filter { it.extension.equals("gb", ignoreCase = true) }
            PlatformType.GBC -> allDemoFiles.filter { it.extension.equals("gbc", ignoreCase = true) }
            PlatformType.GBA -> allDemoFiles.filter { it.extension.equals("gba", ignoreCase = true) }
            PlatformType.PS1 -> allDemoFiles.filter { it.extension.equals("chd", ignoreCase = true) || it.extension.equals("pbp", ignoreCase = true) || it.extension.equals("bin", ignoreCase = true) }
            PlatformType.ARCADE -> allDemoFiles.filter { it.extension.equals("zip", ignoreCase = true) || it.extension.equals("sfc", ignoreCase = true) || it.extension.equals("bin", ignoreCase = true) }
            else -> allDemoFiles
        }.ifEmpty { allDemoFiles }

        val chosenName = synchronized(this) {
            val picked = pickNextDemoRomName(preferred.map { it.name }, lastDemoRomName)
            lastDemoRomName = picked
            picked
        }
        val chosen = preferred.firstOrNull { it.name == chosenName } ?: preferred.first()
        val platform = inferPlatformFromExtension(chosen.extension) ?: PlatformType.GBA
        Log.i(TAG, "Demo Mode random launch ${game.id} (${game.title}) -> ${chosen.name} (${platform.shortCode})")
        return ResolvedDemoRom(file = chosen, platform = platform)
    }

    /**
     * Real Mode scanner: scans `/sdcard/Download/roms/` (and configured ROM dir if distinct)
     * for real user ROM files and generates playable [RetroGame] entries.
     */
    fun scanRealDownloadRoms(
        context: Context,
        configuredRomDir: String? = null,
        onProgress: ((scanned: Int, total: Int, currentFolder: String, foundCount: Int) -> Unit)? = null,
    ): List<RetroGame> {
        val roots = buildList<File> {
            downloadRomsDir()?.let { add(it) }
            configuredRomDir?.trim()?.takeIf { it.isNotEmpty() }?.let { add(File(it)) }
        }.distinctBy { runCatching { it.canonicalPath }.getOrDefault(it.absolutePath) }

        val discovered = mutableListOf<RetroGame>()
        val seenPaths = mutableSetOf<String>()
        val gbaCatalogById = com.yuha.picoretromuseum.repository.MuseumCatalogRepository.initialGames
            .filter { it.platform == PlatformType.GBA }
            .associateBy { it.id }
        // Index bundled 2,120-game cover IDs by (PlatformType, normalizedOfficialTitle) so renamed ROMs
        // identified via internal serial/CRC32 automatically inherit bundled high-res box art!
        val bundledCoverIdByKey = HashMap<Pair<PlatformType, String>, String>()
        runCatching {
            val raw = context.assets.open("demo_catalog_all8.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
            val arr = org.json.JSONObject(raw).optJSONArray("crossPlatformGames")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id", "").trim()
                    val plat = runCatching { PlatformType.valueOf(o.optString("platform", "")) }.getOrNull() ?: continue
                    val en = normalize(o.optString("englishTitle", ""))
                    val zh = normalize(o.optString("title", ""))
                    if (id.isNotEmpty()) {
                        if (en.length >= 2) bundledCoverIdByKey.putIfAbsent(plat to en, id)
                        if (zh.length >= 2) bundledCoverIdByKey.putIfAbsent(plat to zh, id)
                    }
                }
            }
        }

        var totalCandidateFiles = 0
        if (onProgress != null) {
            fun countFiles(dir: File, depth: Int) {
                if (!dir.exists() || !dir.isDirectory || depth > 2) return
                for (f in dir.listFiles().orEmpty()) {
                    if (f.isDirectory) {
                        if (!f.name.equals("covers", ignoreCase = true) && !f.name.equals("videos", ignoreCase = true)) {
                            countFiles(f, depth + 1)
                        }
                    } else if (f.isFile && f.canRead()) {
                        totalCandidateFiles++
                    }
                }
            }
            roots.forEach { countFiles(it, 0) }
            onProgress(0, totalCandidateFiles.coerceAtLeast(1), "准备扫描", 0)
        }
        var scannedCount = 0

        fun visitDir(dir: File, folderPlatformHint: PlatformType?, depth: Int) {
            if (!dir.exists() || !dir.isDirectory || depth > 2) return
            val files = dir.listFiles().orEmpty().sortedBy { it.name.lowercase(Locale.US) }
            for (f in files) {
                if (f.isDirectory) {
                    if (f.name.equals("covers", ignoreCase = true) ||
                        f.name.equals("videos", ignoreCase = true)
                    ) {
                        continue
                    }
                    val hint = inferPlatformFromFolder(f.name) ?: folderPlatformHint
                    visitDir(f, hint, depth + 1)
                } else if (f.isFile && f.canRead()) {
                    scannedCount++
                    if (onProgress != null && (scannedCount == 1 || scannedCount % 3 == 0 || scannedCount == totalCandidateFiles)) {
                        onProgress(scannedCount, totalCandidateFiles.coerceAtLeast(1), dir.name, discovered.size)
                    }
                    val canon = runCatching { f.canonicalPath }.getOrDefault(f.absolutePath)
                    if (!seenPaths.add(canon)) continue
                    val ext = f.extension.lowercase(Locale.US)
                    val platform = if (ext == "zip") {
                        folderPlatformHint ?: inferPlatformFromZip(f)
                    } else {
                        inferPlatformFromExtension(ext) ?: folderPlatformHint
                    } ?: continue

                    // 1. GBA: hardware-first matcher (CRC32 + 0xAC..0xAF official Nintendo Game Code -> alias)
                    if (platform == PlatformType.GBA) {
                        val zipEntry = if (ext == "zip") findMatchingZipEntryName(f, setOf("gba")) else null
                        val gbaHit = RomCatalogMatcher.identifyGbaHardware(context, f, zipEntry)
                        val catalogHit = gbaHit?.gameId?.let { gbaCatalogById[it] }
                        if (catalogHit != null) {
                            discovered += catalogHit.copy(
                                englishTitle = f.nameWithoutExtension,
                                hardwareSerial = gbaHit.hardwareSerial,
                                romCrc32 = gbaHit.romCrc32,
                            )
                            continue
                        }
                    }

                    // 2. Other 7 platforms: hardware-first matcher (PS1 disc SYSTEM.CNF serial / FC&SFC dual-CRC32 / MD&SFC&GB internal header)
                    val zipEntry = if (ext == "zip" && platform != PlatformType.ARCADE) {
                        CoreRegistry.specFor(platform)?.let { findMatchingZipEntryName(f, it.extensions) }
                    } else {
                        null
                    }
                    val multiHit = if (platform != PlatformType.GBA) {
                        RomCatalogMatcher.identifyMultiPlatformRom(context, platform, f, zipEntry)
                    } else {
                        null
                    }
                    val fallbackTitle = f.nameWithoutExtension.replace(PAREN_OR_BRACKET, " ").replace('_', ' ').trim()
                        .ifEmpty { f.nameWithoutExtension }
                    val finalTitle = multiHit?.title?.takeIf { it.isNotBlank() } ?: fallbackTitle
                    val finalYear = multiHit?.releaseYear?.takeIf { it > 1970 }
                        ?: (platform.eraYear.toIntOrNull() ?: 1995)
                    val finalGenreId = RomCatalogMatcher.mapGenreToCatalogId(multiHit?.genre)
                    val finalSeriesId = RomCatalogMatcher.mapSeriesToCatalogId(finalTitle)
                        ?: "series_real_${platform.name.lowercase(Locale.US)}"
                    val finalPubId = RomCatalogMatcher.mapPublisherToCatalogId(multiHit?.publisher)
                        ?: "pub_real_${platform.name.lowercase(Locale.US)}"
                    val finalDesc = multiHit?.description?.takeIf { it.isNotBlank() }
                        ?: buildString {
                            append(platform.displayName)
                            multiHit?.publisher?.takeIf { it.isNotBlank() }?.let { append(" · $it") }
                            multiHit?.hardwareSerial?.takeIf { it.isNotBlank() }?.let { append(" · 编号 $it") }
                            append(" · 本地 ROM：${f.name}")
                        }
                    val matchedBundledId = bundledCoverIdByKey[platform to normalize(finalTitle)]
                    discovered += RetroGame(
                        id = matchedBundledId ?: "real_${platform.name.lowercase(Locale.US)}_${abs(canon.hashCode())}",
                        title = finalTitle,
                        englishTitle = f.nameWithoutExtension,
                        pinyinInitials = finalTitle.take(1).uppercase(Locale.US),
                        isPureEnglish = finalTitle.all { it.code < 128 },
                        platform = platform,
                        seriesId = finalSeriesId,
                        genreId = finalGenreId,
                        publisherId = finalPubId,
                        releaseYear = finalYear,
                        description = finalDesc,
                        boxColorHex = 0xFF1E293B,
                        accentColorHex = 0xFF38BDF8,
                        cartColorHex = 0xFF334155,
                        hardwareSerial = multiHit?.hardwareSerial.orEmpty(),
                        romCrc32 = multiHit?.romCrc32.orEmpty(),
                    )
                }
            }
        }

        roots.forEach { visitDir(it, null, 0) }
        onProgress?.invoke(totalCandidateFiles.coerceAtLeast(1), totalCandidateFiles.coerceAtLeast(1), "完成", discovered.size)
        Log.i(TAG, "Real Mode scanned ${discovered.size} ROMs from Download/roms")
        return discovered
    }

    fun hasAllFilesPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching { Environment.isExternalStorageManager() }.getOrDefault(false)
        } else {
            true
        }
    }

    /**
     * Hardware-first local cover lookup:
     * 1. Internal hardware serial (SLUS-00594, BPEE, MK-1053)
     * 2. ROM CRC32 hex (A1B2C3D4)
     * 3. Canonical game ID (gba_456)
     * 4. Official hardware-identified title
     * 5. ROM filename (last resort only)
     */
    fun findLocalCoverForGame(
        game: RetroGame,
        suffix: String = "",
        configuredRomDir: String? = null,
    ): File? {
        val keys = listOf(
            game.hardwareSerial,
            game.romCrc32,
            game.id,
            game.title,
            game.englishTitle,
        ).map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        for (k in keys) {
            findLocalCoverFile(game.platform, k, suffix, configuredRomDir)?.let { return it }
        }
        return null
    }

    /** Hardware-first local preview video lookup (serial -> CRC32 -> canonical ID -> title -> filename). */
    fun findLocalVideoForGame(
        game: RetroGame,
        configuredRomDir: String? = null,
    ): File? {
        val keys = listOf(
            game.hardwareSerial,
            game.romCrc32,
            game.id,
            game.title,
            game.englishTitle,
        ).map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        for (k in keys) {
            findLocalVideoFile(game.platform, k, configuredRomDir)?.let { return it }
        }
        return null
    }

    /**
     * Per-platform local cover lookup for Real Mode:
     * Checks `/sdcard/Download/roms/<platform>/covers/<stem>[suffix].(webp|png|jpg|jpeg)`
     * and `/sdcard/Download/roms/<platform>/<stem>[suffix].(webp|png|jpg|jpeg)`.
     * Never uses a single global covers folder so large multi-platform libraries stay isolated.
     */
    fun findLocalCoverFile(
        platform: PlatformType,
        stem: String,
        suffix: String = "",
        configuredRomDir: String? = null,
    ): File? {
        val cleanStem = stem.trim()
        if (cleanStem.isEmpty()) return null
        val roots = buildMediaRoots(configuredRomDir)
        val aliases = platformFolderAliases(platform)
        val names = buildList {
            if (suffix.isNotEmpty()) add("$cleanStem$suffix")
            if (suffix.isEmpty() || suffix == "_front") add(cleanStem)
        }.distinct()
        val exts = listOf("webp", "png", "jpg", "jpeg")

        for (root in roots) {
            if (!root.exists() || !root.isDirectory) continue
            for (alias in aliases) {
                val platDir = File(root, alias)
                if (!platDir.isDirectory) continue
                val searchDirs = listOf(File(platDir, "covers"), platDir)
                for (dir in searchDirs) {
                    if (!dir.isDirectory) continue
                    for (baseName in names) {
                        for (ext in exts) {
                            val candidate = File(dir, "$baseName.$ext")
                            if (candidate.isFile && candidate.canRead() && candidate.length() > 0L) {
                                return candidate
                            }
                        }
                    }
                }
            }
        }
        return null
    }

    /**
     * Per-platform local preview video lookup for Real Mode:
     * Checks `/sdcard/Download/roms/<platform>/videos/<stem>.(mp4|webm|mkv)`
     * and `/sdcard/Download/roms/<platform>/<stem>.(mp4|webm|mkv)`.
     */
    fun findLocalVideoFile(
        platform: PlatformType,
        stem: String,
        configuredRomDir: String? = null,
    ): File? {
        val cleanStem = stem.trim()
        if (cleanStem.isEmpty()) return null
        val roots = buildMediaRoots(configuredRomDir)
        val aliases = platformFolderAliases(platform)
        val exts = listOf("mp4", "webm", "mkv")

        for (root in roots) {
            if (!root.exists() || !root.isDirectory) continue
            for (alias in aliases) {
                val platDir = File(root, alias)
                if (!platDir.isDirectory) continue
                val searchDirs = listOf(File(platDir, "videos"), platDir)
                for (dir in searchDirs) {
                    if (!dir.isDirectory) continue
                    for (ext in exts) {
                        val candidate = File(dir, "$cleanStem.$ext")
                        if (candidate.isFile && candidate.canRead() && candidate.length() > 0L) {
                            return candidate
                        }
                    }
                }
            }
        }
        return null
    }

    private fun buildMediaRoots(configuredRomDir: String?): List<File> =
        buildList {
            downloadRomsDir()?.let { add(it) }
            configuredRomDir?.trim()?.takeIf { it.isNotEmpty() }?.let { add(File(it)) }
        }.distinctBy { runCatching { it.canonicalPath }.getOrDefault(it.absolutePath) }

    private fun platformFolderAliases(platform: PlatformType): List<String> =
        buildList {
            CoreRegistry.specFor(platform)?.folderAliases?.let { addAll(it) }
            add(platform.shortCode.lowercase(Locale.US))
            add(platform.name.lowercase(Locale.US))
        }.distinct()

    fun downloadRomsDir(): File? {
        val publicDl = runCatching {
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        }.getOrNull()
        val candidate = publicDl?.let { File(it, "roms") } ?: File("/sdcard/Download/roms")
        return candidate
    }

    private fun inferPlatformFromExtension(ext: String): PlatformType? = when (ext.lowercase(Locale.US)) {
        "gba" -> PlatformType.GBA
        "gbc" -> PlatformType.GBC
        "gb" -> PlatformType.GB
        "nes", "fds", "unf" -> PlatformType.FC
        "sfc", "smc", "fig" -> PlatformType.SFC
        "md", "gen", "smd", "bin" -> PlatformType.MD
        "cue", "chd", "pbp", "iso", "img", "m3u" -> PlatformType.PS1
        else -> null
    }

    private fun inferPlatformFromFolder(folderName: String): PlatformType? {
        val key = folderName.lowercase(Locale.US)
        return PlatformType.chronologicalBays
            .mapNotNull { CoreRegistry.specFor(it) }
            .firstOrNull { spec -> spec.folderAliases.any { it.equals(key, ignoreCase = true) } }
            ?.platform
    }

    private fun inferPlatformFromZip(zipFile: File): PlatformType? =
        runCatching {
            ZipInputStream(zipFile.inputStream().buffered()).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory) {
                        val ext = entry.name.substringAfterLast('.', "").lowercase(Locale.US)
                        inferPlatformFromExtension(ext)?.let { return it }
                    }
                    entry = zis.nextEntry
                }
            }
            null
        }.getOrNull()

    private fun extractAssetDemoRoms(context: Context): File? =
        runCatching {
            val entries = context.assets.list("roms/demo").orEmpty()
            if (entries.isEmpty()) return null
            val outDir = File(context.cacheDir, "asset_demo_roms").apply { mkdirs() }
            for (name in entries) {
                val target = File(outDir, name)
                if (!target.exists() || target.length() == 0L) {
                    context.assets.open("roms/demo/$name").use { input ->
                        target.outputStream().use { output -> input.copyTo(output) }
                    }
                }
            }
            outDir
        }.onFailure { err ->
            Log.e(TAG, "Failed extracting bundled demo ROMs", err)
        }.getOrNull()

    private fun extractAssetRoms(context: Context): File? =
        runCatching {
            val entries = context.assets.list("roms").orEmpty()
            if (entries.isEmpty()) return null
            val outDir = File(context.cacheDir, "asset_roms").apply { mkdirs() }
            for (name in entries) {
                val sub = context.assets.list("roms/$name").orEmpty()
                if (sub.isNotEmpty()) continue
                val target = File(outDir, name)
                if (!target.exists() || target.length() == 0L) {
                    context.assets.open("roms/$name").use { input ->
                        target.outputStream().use { output -> input.copyTo(output) }
                    }
                }
            }
            outDir
        }.getOrNull()

    private data class RomCandidate(
        val file: File,
        val stem: String,
        val isPlatformSpecificDir: Boolean,
        val isZip: Boolean,
        val zipEntryName: String? = null,
    )
}
