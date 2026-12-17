package com.yuha.picoretromuseum.ui.planar

import com.yuha.picoretromuseum.model.PlatformType

data class HardwareSpecRow(
    val label: String,
    val value: String,
)

data class HomePlatformThemeSpec(
    val eraCode: String,
    val eraTagline: String,
    val accentPrimaryHex: Long,
    val accentSecondaryHex: Long,
    val pillFillColors: List<Long>,
    val pillBorderColors: List<Long>,
    val badgeDots: List<Long>,
    val hardwareSpecs: List<HardwareSpecRow>,
)

fun homePlatformThemeSpec(platform: PlatformType): HomePlatformThemeSpec = when (platform) {
    PlatformType.FC -> HomePlatformThemeSpec(
        eraCode = "1983",
        eraTagline = "1983 · 8-BIT CARTRIDGE · CLASSIC",
        accentPrimaryHex = 0xFFA41A24,
        accentSecondaryHex = 0xFFF2C94C,
        pillFillColors = listOf(0xD98F1420, 0xCC5B0F17),
        pillBorderColors = listOf(0xFFF6D365, 0xFFFF7B72, 0xFFF6D365),
        badgeDots = listOf(0xFFF6F2E9, 0xFFA41A24, 0xFFF2C94C),
        hardwareSpecs = listOf(
            HardwareSpecRow("CPU", "1.79 MHz Ricoh 2A03"),
            HardwareSpecRow("RAM", "2 KB Main / 2 KB VRAM"),
            HardwareSpecRow("AUDIO", "5-Channel APU"),
            HardwareSpecRow("VIDEO", "256×240 · 52 Colors"),
        ),
    )

    PlatformType.ARCADE -> HomePlatformThemeSpec(
        eraCode = "1986",
        eraTagline = "1986 · COIN-OP ARCADE · GOLDEN AGE",
        accentPrimaryHex = 0xFF22E4FF,
        accentSecondaryHex = 0xFFFF38B8,
        pillFillColors = listOf(0xB8185A8A, 0xB86A1E7A),
        pillBorderColors = listOf(0xFF22E4FF, 0xFFFF38B8),
        badgeDots = listOf(0xFF22E4FF, 0xFFFF38B8, 0xFFFACC15),
        hardwareSpecs = listOf(
            HardwareSpecRow("DISPLAY", "320×224 RGB CRT 15.7kHz"),
            HardwareSpecRow("SYSTEM", "56-Pin JAMMA Standard"),
            HardwareSpecRow("CPU ARCH", "Dual 68000 + Z80"),
            HardwareSpecRow("SOUND", "FM Synth + PSG"),
        ),
    )

    PlatformType.MD -> HomePlatformThemeSpec(
        eraCode = "1988",
        eraTagline = "1988 · 16-BIT BLAST · MEGA DRIVE",
        accentPrimaryHex = 0xFF2E7BFF,
        accentSecondaryHex = 0xFFE8C15A,
        pillFillColors = listOf(0xCC164EA8, 0xCC0D2E6B),
        pillBorderColors = listOf(0xFF56A8FF, 0xFFE8C15A, 0xFF56A8FF),
        badgeDots = listOf(0xFF2E7BFF, 0xFFE8C15A, 0xFF1F2937),
        hardwareSpecs = listOf(
            HardwareSpecRow("CPU", "Motorola 68000 @ 7.67 MHz"),
            HardwareSpecRow("CO-CPU", "Zilog Z80A @ 3.58 MHz"),
            HardwareSpecRow("AUDIO", "YM2612 6-Ch FM Synth"),
            HardwareSpecRow("PALETTE", "512 Master Colors"),
        ),
    )

    PlatformType.SFC -> HomePlatformThemeSpec(
        eraCode = "1990",
        eraTagline = "1990 · MODE-7 16-BIT · CLASSIC",
        accentPrimaryHex = 0xFF60A5FA,
        accentSecondaryHex = 0xFFEA4335,
        pillFillColors = listOf(0xBF475569, 0xBF334155),
        pillBorderColors = listOf(0xFFEF4444, 0xFFFACC15, 0xFF22C55E, 0xFF3B82F6),
        badgeDots = listOf(0xFFEF4444, 0xFFFACC15, 0xFF22C55E, 0xFF3B82F6),
        hardwareSpecs = listOf(
            HardwareSpecRow("CPU", "Ricoh 5A22 65C816 3.58MHz"),
            HardwareSpecRow("GRAPHICS", "S-PPU Mode-7 Scaling"),
            HardwareSpecRow("SOUND", "Sony SPC700 8-Ch DSP"),
            HardwareSpecRow("MEMORY", "128 KB RAM / 64 KB VRAM"),
        ),
    )

    PlatformType.PS1 -> HomePlatformThemeSpec(
        eraCode = "1994",
        eraTagline = "1994 · 32-BIT CD-ROM · POLYGON ERA",
        accentPrimaryHex = 0xFF38BDF8,
        accentSecondaryHex = 0xFF2EE59D,
        pillFillColors = listOf(0xBF1E5B70, 0xBF28384A),
        pillBorderColors = listOf(0xFF2EE59D, 0xFF38BDF8, 0xFFF472B6, 0xFFFB7185),
        badgeDots = listOf(0xFF2EE59D, 0xFFFB7185, 0xFF60A5FA, 0xFFF472B6),
        hardwareSpecs = listOf(
            HardwareSpecRow("CPU", "MIPS R3000A @ 33.9 MHz"),
            HardwareSpecRow("MEDIA", "2× CD-ROM 650 MB"),
            HardwareSpecRow("3D GTE", "360K Polygons / Sec"),
            HardwareSpecRow("MEMORY", "2 MB RAM + 1 MB VRAM"),
        ),
    )

    PlatformType.GBC -> HomePlatformThemeSpec(
        eraCode = "1998",
        eraTagline = "1998 · COLOR POCKET · HANDHELD",
        accentPrimaryHex = 0xFF9333EA,
        accentSecondaryHex = 0xFF14B8A6,
        pillFillColors = listOf(0xCC6D28D9, 0xCC4C1D95),
        pillBorderColors = listOf(0xFFC084FC, 0xFF2DD4BF, 0xFFFACC15),
        badgeDots = listOf(0xFFEF4444, 0xFFFACC15, 0xFF14B8A6, 0xFF9333EA),
        hardwareSpecs = listOf(
            HardwareSpecRow("CPU", "Sharp LR35902 @ 8.38 MHz"),
            HardwareSpecRow("DISPLAY", "160×144 TFT · 56 Colors"),
            HardwareSpecRow("MEMORY", "32 KB RAM + 16 KB VRAM"),
            HardwareSpecRow("LINK", "Infrared + 4-Ch Audio"),
        ),
    )

    PlatformType.GBA -> HomePlatformThemeSpec(
        eraCode = "2001",
        eraTagline = "2001 · Y2K 32-BIT · POCKET",
        accentPrimaryHex = 0xFF38E8FF,
        accentSecondaryHex = 0xFF94A3B8,
        pillFillColors = listOf(0xCC0E7490, 0xCC1E3A5F),
        pillBorderColors = listOf(0xFF67E8F9, 0xFFE2E8F0, 0xFF38BDF8),
        badgeDots = listOf(0xFFE2E8F0, 0xFF38E8FF, 0xFF3B82F6),
        hardwareSpecs = listOf(
            HardwareSpecRow("CPU", "32-BIT ARM7TDMI 16.8MHz"),
            HardwareSpecRow("DISPLAY", "240×160 Reflective TFT"),
            HardwareSpecRow("MEMORY", "32 KB+256 KB WRAM · 96K VR"),
            HardwareSpecRow("PALETTE", "32,768 Colors · Dual Audio"),
        ),
    )

    else -> HomePlatformThemeSpec(
        eraCode = platform.eraYear,
        eraTagline = "${platform.eraYear} · ${platform.mediaLabel}",
        accentPrimaryHex = platform.primaryColorHex,
        accentSecondaryHex = 0xFFFACC15,
        pillFillColors = listOf(0xBF334155, 0xBF1E293B),
        pillBorderColors = listOf(platform.primaryColorHex, 0xFFFFFFFF),
        badgeDots = listOf(platform.primaryColorHex, 0xFFFACC15),
        hardwareSpecs = listOf(
            HardwareSpecRow("PLATFORM", platform.displayName),
            HardwareSpecRow("ERA", platform.eraYear),
            HardwareSpecRow("MEDIA", platform.mediaLabel),
            HardwareSpecRow("CODE", platform.shortCode),
        ),
    )
}
