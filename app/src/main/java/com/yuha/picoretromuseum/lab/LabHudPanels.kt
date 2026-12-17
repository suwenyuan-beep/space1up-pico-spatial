package com.yuha.picoretromuseum.lab

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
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
import java.util.Locale

/**
 * Top-Right Toggleable Spatial Benchmark HUD:
 * Real-time FPS / Avg & P95 Frame Time / Particle CPU / LOD0 Count / Batch Draw Calls / Memory PSS / Stress Tiers [24/36/48/64].
 */
@Composable
fun LabBenchmarkHudPanel(
    state: LabControlState,
    onSelectStressCount: (Int) -> Unit,
) {
    val t = state.telemetry
    if (!state.hudVisible) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(8.dp),
            contentAlignment = Alignment.TopEnd,
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xB80F172A))
                    .border(1.dp, Color(0x6694A3B8), RoundedCornerShape(16.dp))
                    .clickable { state.hudVisible = true }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Text(
                    text = "📊 展开性能 HUD (${String.format(Locale.US, "%.0f", t.fps)} Hz)",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFF4ADE80),
                )
            }
        }
        return
    }

    val fpsColor = when {
        t.fps >= 84f -> Color(0xFF4ADE80) // Crisp green (90Hz locked)
        t.fps >= 70f -> Color(0xFFFACC15) // Amber
        else -> Color(0xFFF87171)         // Red warning
    }
    val p95Color = if (t.p95FrameMs <= 11.5f) Color(0xFF86EFAC) else Color(0xFFFCA5A5)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(22.dp))
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xD9111827), Color(0xCC090E1A))
                )
            )
            .border(1.2.dp, Color(0x66CBD5E1), RoundedCornerShape(22.dp))
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "空间性能与效果验证 HUD · Zoom & Zero-G Lab",
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFFF1F5F9),
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(99.dp))
                    .background(Color(0x28FFFFFF))
                    .clickable { state.hudVisible = false }
                    .padding(horizontal = 10.dp, vertical = 3.dp),
            ) {
                Text("隐藏", fontSize = 11.5.sp, color = Color(0xFFCBD5E1))
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(Color(0x33FFFFFF))
        )

        // Primary 90Hz FPS + Frame Time row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = String.format(
                    Locale.US,
                    "FPS: %.1f Hz (Avg: %.1f ms)",
                    t.fps,
                    t.avgFrameMs,
                ),
                fontSize = 18.sp,
                fontWeight = FontWeight.ExtraBold,
                color = fpsColor,
            )
            Text(
                text = String.format(Locale.US, "P95: %.1f ms", t.p95FrameMs),
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = p95Color,
            )
        }

        Text(
            text = "当前层级：${state.currentLayer.titleZh} (${t.zoneLabel})",
            fontSize = 13.sp,
            color = Color(0xFFE2E8F0),
            fontWeight = FontWeight.Medium,
        )
        Text(
            text = String.format(
                Locale.US,
                "近景 3D 实体 (LOD0)：%d 枚  |  粒子/星点：%d 颗 (Batch Draw: %d)",
                t.lod0EntityCount,
                t.activeParticleCount,
                t.batchDrawCalls,
            ),
            fontSize = 12.5.sp,
            color = Color(0xFFCBD5E1),
        )
        Text(
            text = String.format(
                Locale.US,
                "粒子 CPU：%.2f ms  |  无重力物理：%.2f ms  |  内存 PSS：%.0f MB (Heap %.0f MB)",
                t.particleUpdateMs,
                t.physicsUpdateMs,
                t.pssMb,
                t.javaHeapMb,
            ),
            fontSize = 12.sp,
            color = Color(0xFF94A3B8),
        )

        // Warp / Soak / Scale live badge
        val statusText = when {
            t.soakRunning -> "🧪 自动压测进行中：第 ${t.soakCompletedCycles}/${t.soakTargetCycles} 轮正向+逆向穿梭"
            t.activeScaleLabel.isNotEmpty() -> "🔍 ${t.activeScaleLabel}"
            else -> "✨ ${t.warpPhaseLabel}"
        }
        Text(
            text = statusText,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (t.isWarping || t.soakRunning) Color(0xFF38BDF8) else Color(0xFFCBD5E1),
        )

        // Stress Test Tiers: [24] [36] [48] [64]
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "L3 压力测试档位：",
                fontSize = 12.5.sp,
                color = Color(0xFFE2E8F0),
                fontWeight = FontWeight.SemiBold,
            )
            listOf(24, 36, 48, 64).forEach { tier ->
                val selected = state.stressCartCount == tier
                LabPillButton(
                    text = "${tier}枚",
                    selected = selected,
                    accent = Color(0xFF38BDF8),
                    onClick = { onSelectStressCount(tier) },
                )
            }
        }
    }
}

/**
 * Bottom-Left Collapsible Parameter Tuning Console for 2:23~2:26 Hyperspace Streaks & Zero-G Lab.
 */
@Composable
fun LabParameterControlPanel(
    state: LabControlState,
    onTriggerForwardWarp: () -> Unit,
    onTriggerReverseWarp: () -> Unit,
    onJumpLayer: (LabLayer) -> Unit,
    onTriggerImpulse: () -> Unit,
    onResetLayout: () -> Unit,
    onStartSoak20: () -> Unit,
    onExitLab: () -> Unit,
) {
    if (!state.controlsExpanded) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(8.dp),
            contentAlignment = Alignment.BottomStart,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LabPillButton(
                    text = "🎛 展开 Lab 调参台",
                    selected = true,
                    accent = Color(0xFF38BDF8),
                    onClick = { state.controlsExpanded = true },
                )
                LabPillButton(
                    text = "▶ 正向穿梭",
                    selected = false,
                    accent = Color(0xFFFFFFFF),
                    onClick = onTriggerForwardWarp,
                )
                LabPillButton(
                    text = "◀ 逆向返回",
                    selected = false,
                    accent = Color(0xFFE2E8F0),
                    onClick = onTriggerReverseWarp,
                )
            }
        }
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(22.dp))
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xD90F172A), Color(0xCC090D16))
                )
            )
            .border(1.2.dp, Color(0x6694A3B8), RoundedCornerShape(22.dp))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Header + Collapse + Exit
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "🧪 2:23~2:26 纯白径向光粒穿梭 & 无重力调参台",
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFFF8FAFC),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LabPillButton(
                    text = "收起",
                    selected = false,
                    accent = Color(0xFF94A3B8),
                    onClick = { state.controlsExpanded = false },
                )
                LabPillButton(
                    text = "退出 Lab ✕",
                    selected = false,
                    accent = Color(0xFFF87171),
                    onClick = onExitLab,
                )
            }
        }

        // Row 1: Direct Warp Triggers + Layer Switcher
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LabPillButton(
                text = "▶ 正向穿梭 (2:23~2:26)",
                selected = true,
                accent = Color(0xFFFFFFFF),
                onClick = onTriggerForwardWarp,
            )
            LabPillButton(
                text = "◀ 逆向倒吸返回",
                selected = false,
                accent = Color(0xFF7DD3FC),
                onClick = onTriggerReverseWarp,
            )
            LabPillButton(
                text = if (state.autoLoopWarp) "🔁 自动循环中" else "⏸ 已暂停循环",
                selected = state.autoLoopWarp,
                accent = Color(0xFF4ADE80),
                onClick = { state.autoLoopWarp = !state.autoLoopWarp },
            )
            Spacer(modifier = Modifier.weight(1f))
            LabLayer.entries.forEach { layer ->
                LabPillButton(
                    text = "L${layer.levelNumber}",
                    selected = state.currentLayer == layer,
                    accent = Color(0xFF38BDF8),
                    onClick = { onJumpLayer(layer) },
                )
            }
        }

        // Row 2: Particle Count (600 / 1000 / 1500) + Duration (1.2s / 1.8s / 2.4s)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("粒子数:", fontSize = 12.sp, color = Color(0xFFCBD5E1))
            listOf(600, 1000, 1200, 1500).forEach { count ->
                LabPillButton(
                    text = "$count",
                    selected = state.particleCount == count,
                    accent = Color(0xFFFFFFFF),
                    onClick = { state.particleCount = count },
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            Text("时长:", fontSize = 12.sp, color = Color(0xFFCBD5E1))
            listOf(1.2f, 1.8f, 2.4f).forEach { sec ->
                LabPillButton(
                    text = "${sec}s",
                    selected = kotlin.math.abs(state.warpDurationSec - sec) < 0.05f,
                    accent = Color(0xFF7DD3FC),
                    onClick = { state.warpDurationSec = sec },
                )
            }
        }

        // Row 3: Streak Length Multiplier + Zero-G Physics Test + 20x Soak Test
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("拉丝倍率:", fontSize = 12.sp, color = Color(0xFFCBD5E1))
            listOf(0.7f, 1.0f, 1.25f, 1.6f, 2.2f).forEach { mult ->
                LabPillButton(
                    text = "${mult}x",
                    selected = kotlin.math.abs(state.streakMultiplier - mult) < 0.05f,
                    accent = Color(0xFFE2E8F0),
                    onClick = { state.streakMultiplier = mult },
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            LabPillButton(
                text = "💥 轻推扰动",
                selected = false,
                accent = Color(0xFFFACC15),
                onClick = onTriggerImpulse,
            )
            LabPillButton(
                text = "↺ 复位",
                selected = false,
                accent = Color(0xFF94A3B8),
                onClick = onResetLayout,
            )
            LabPillButton(
                text = if (state.telemetry.soakRunning) "⏳ 压测中" else "🧪 20次穿梭压测",
                selected = state.telemetry.soakRunning,
                accent = Color(0xFF4ADE80),
                onClick = onStartSoak20,
            )
        }

        // Bottom live gesture guidance bar
        Text(
            text = "手势提示：${state.telemetry.lastGestureHint}",
            fontSize = 11.5.sp,
            color = Color(0xFF94A3B8),
            maxLines = 1,
        )
    }
}

@Composable
private fun LabPillButton(
    text: String,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) accent.copy(alpha = 0.28f) else Color(0x1EFFFFFF))
            .border(
                width = if (selected) 1.4.dp else 1.dp,
                color = if (selected) accent else Color(0x38FFFFFF),
                shape = RoundedCornerShape(12.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            fontSize = 11.5.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) Color.White else Color(0xFFE2E8F0),
        )
    }
}
