package com.yuha.picoretromuseum.ui.ingame

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.foundation.hover.spatialHoverEffect
import com.pico.spatial.ui.graphics.SpatialHoverStyle
import com.yuha.picoretromuseum.state.MuseumController
import com.yuha.picoretromuseum.ui.planar.PlanarColors
import com.yuha.picoretromuseum.ui.planar.PlanarPillButton

fun openAllFilesStoragePermissionSettings(ctx: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        runCatching {
            val intent = Intent(
                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.parse("package:${ctx.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(intent)
        }.onFailure {
            runCatching {
                val fallback = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                ctx.startActivity(fallback)
            }
        }
    }
}

/**
 * Shared Local ROM Refresh + Real-Time Import Progress Bar + Permission Status Card
 * used identically in BOTH 2D Settings (SettingsCenterStage) and 3D Dock Settings (DockControlPlanarWindow).
 */
@Composable
fun LocalRomImportStatusCard(
    controller: MuseumController,
    hasStoragePerm: Boolean,
    hasHandPerm: Boolean,
    onRequestStoragePerm: () -> Unit,
    onRequestHandPerm: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scanning = controller.isScanningRoms
    val progress = controller.romScanProgress.coerceIn(0f, 1f)
    val pct = (progress * 100f).toInt()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(PlanarColors.Surface)
            .border(1.dp, PlanarColors.BorderSoft, RoundedCornerShape(18.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Top row: Refresh Local ROMs button + Storage & Hand Permission Status Badges
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .spatialHoverEffect(SpatialHoverStyle.Highlight)
                    .background(
                        if (scanning) Color(0x660284C7) else PlanarColors.PillActive,
                    )
                    .border(1.2.dp, PlanarColors.AccentCyan, RoundedCornerShape(12.dp))
                    .clickable(enabled = !scanning) {
                        controller.refreshLocalRomsWithProgress()
                    }
                    .padding(horizontal = 16.dp, vertical = 9.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (scanning) "⏳ 正在扫描 roms ($pct%)..." else "🔄 刷新本地 roms 文件夹",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (scanning) Color.White else PlanarColors.PillActiveContent,
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                // Storage Permission Badge
                PermissionStatusChip(
                    granted = hasStoragePerm,
                    grantedLabel = "✅ 存储权限：已获取",
                    pendingLabel = "🔓 获取存储权限",
                    onClick = onRequestStoragePerm,
                )
                // Hand Tracking Permission Badge
                PermissionStatusChip(
                    granted = hasHandPerm,
                    grantedLabel = "✅ 手势权限：已获取",
                    pendingLabel = "🖐 获取手势权限",
                    onClick = onRequestHandPerm,
                )
            }
        }

        // Progress Bar (visible while scanning OR right after completion)
        if (scanning || progress > 0f) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = controller.romScanPhaseText.ifBlank { "准备导入..." },
                        fontSize = 11.sp,
                        color = if (scanning) PlanarColors.AccentCyan else Color(0xFF6EE7B7),
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "$pct%",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(99.dp))
                        .background(PlanarColors.Surface)
                        .border(0.8.dp, PlanarColors.BorderSoft, RoundedCornerShape(99.dp)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progress.coerceAtLeast(0.02f))
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(99.dp))
                            .background(
                                Brush.horizontalGradient(
                                    if (scanning) {
                                        listOf(Color(0xFF0284C7), Color(0xFF38BDF8))
                                    } else {
                                        listOf(Color(0xFF059669), Color(0xFF34D399))
                                    },
                                ),
                            ),
                    )
                }
            }
        }

        // Detailed Import Status Summary
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(PlanarColors.Surface)
                .border(1.dp, PlanarColors.BorderSoft, RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 9.dp),
        ) {
            Text(
                text = controller.romScanResultSummary,
                fontSize = 11.5.sp,
                color = Color.White.copy(alpha = 0.92f),
            )
        }
    }
}

@Composable
private fun PermissionStatusChip(
    granted: Boolean,
    grantedLabel: String,
    pendingLabel: String,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(99.dp)
    Box(
        modifier = Modifier
            .clip(shape)
            .spatialHoverEffect(SpatialHoverStyle.Highlight)
            .background(if (granted) Color(0x38059669) else Color(0xB8DC2626))
            .border(
                width = 1.dp,
                color = if (granted) Color(0xCC34D399) else Color(0xFFFCA5A5),
                shape = shape,
            )
            .clickable(enabled = !granted, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = if (granted) grantedLabel else pendingLabel,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Bold,
            color = if (granted) Color(0xFFA7F3D0) else Color.White,
        )
    }
}
