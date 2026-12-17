package com.yuha.picoretromuseum.emulator

import android.content.Context
import com.yuha.picoretromuseum.model.PlatformType
import java.io.File

data class LibretroCoreSpec(
    val platform: PlatformType,
    val libraryName: String,
    val folderAliases: List<String>,
    val extensions: Set<String>,
    val defaultWidth: Int,
    val defaultHeight: Int,
)

/**
 * Maps museum hardware platforms to bundled arm64-v8a libretro core shared libraries.
 */
object CoreRegistry {
    private val specs: Map<PlatformType, LibretroCoreSpec> = listOf(
        LibretroCoreSpec(
            platform = PlatformType.FC,
            libraryName = "libcore_fceumm.so",
            folderAliases = listOf("nes", "fc", "famicom"),
            extensions = setOf("nes", "fds", "unf", "unif"),
            defaultWidth = 256,
            defaultHeight = 240,
        ),
        LibretroCoreSpec(
            platform = PlatformType.SFC,
            libraryName = "libcore_snes9x.so",
            folderAliases = listOf("sfc", "snes", "superfamicom"),
            extensions = setOf("sfc", "smc", "fig", "swc"),
            defaultWidth = 256,
            defaultHeight = 224,
        ),
        LibretroCoreSpec(
            platform = PlatformType.MD,
            libraryName = "libcore_genesis_plus_gx.so",
            folderAliases = listOf("md", "genesis", "megadrive", "smd"),
            extensions = setOf("md", "gen", "smd", "bin"),
            defaultWidth = 320,
            defaultHeight = 224,
        ),
        LibretroCoreSpec(
            platform = PlatformType.GB,
            libraryName = "libcore_mgba.so",
            folderAliases = listOf("gb", "gameboy"),
            extensions = setOf("gb", "gbc"),
            defaultWidth = 160,
            defaultHeight = 144,
        ),
        LibretroCoreSpec(
            platform = PlatformType.GBC,
            libraryName = "libcore_mgba.so",
            folderAliases = listOf("gbc", "gb", "gameboycolor"),
            extensions = setOf("gbc", "gb"),
            defaultWidth = 160,
            defaultHeight = 144,
        ),
        LibretroCoreSpec(
            platform = PlatformType.GBA,
            libraryName = "libcore_mgba.so",
            folderAliases = listOf("gba"),
            extensions = setOf("gba"),
            defaultWidth = 240,
            defaultHeight = 160,
        ),
        LibretroCoreSpec(
            platform = PlatformType.ARCADE,
            libraryName = "libcore_fbneo.so",
            folderAliases = listOf("arcade", "fbneo", "fba", "mame"),
            extensions = setOf("zip", "7z"),
            defaultWidth = 320,
            defaultHeight = 224,
        ),
        LibretroCoreSpec(
            platform = PlatformType.PS1,
            libraryName = "libcore_pcsx_rearmed.so",
            folderAliases = listOf("ps1", "psx", "playstation"),
            extensions = setOf("chd", "pbp", "cue", "bin", "iso", "img"),
            defaultWidth = 320,
            defaultHeight = 240,
        ),
    ).associateBy { it.platform }

    fun specFor(platform: PlatformType): LibretroCoreSpec? = specs[platform]

    fun resolveCorePath(context: Context, spec: LibretroCoreSpec): String {
        val nativeDir = context.applicationInfo.nativeLibraryDir
        val candidate = File(nativeDir, spec.libraryName)
        return if (candidate.exists()) candidate.absolutePath else spec.libraryName
    }
}
