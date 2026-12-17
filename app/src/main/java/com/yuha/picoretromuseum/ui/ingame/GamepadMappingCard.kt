package com.yuha.picoretromuseum.ui.ingame

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.foundation.hover.spatialHoverEffect
import com.pico.spatial.ui.graphics.SpatialHoverStyle
import com.yuha.picoretromuseum.emulator.BluetoothPadPreset
import com.yuha.picoretromuseum.emulator.GamepadInputMapper
import com.yuha.picoretromuseum.emulator.PicoControlPreset
import com.yuha.picoretromuseum.emulator.PicoPhysicalInput
import com.yuha.picoretromuseum.emulator.RetroActionButton
import com.yuha.picoretromuseum.state.MuseumController
import com.yuha.picoretromuseum.ui.planar.PlanarColors
import com.yuha.picoretromuseum.ui.planar.PlanarPillButton

/**
 * Shared PICO 6DoF & Bluetooth Gamepad Key Mapping Card used in BOTH 2D Settings and 3D Dock Settings.
 */
@Composable
fun GamepadMappingCard(
    controller: MuseumController,
    modifier: Modifier = Modifier,
) {
    var modeTab by remember { mutableIntStateOf(0) } // 0 = PICO 6DoF, 1 = Bluetooth Gamepad

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(PlanarColors.Surface)
            .border(1.dp, PlanarColors.BorderSoft, RoundedCornerShape(18.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(PlanarColors.Surface)
                    .border(1.dp, PlanarColors.BorderSoft, RoundedCornerShape(12.dp))
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                listOf("🕹 PICO 手柄映射", "🎮 蓝牙手柄映射").forEachIndexed { idx, title ->
                    val active = modeTab == idx
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(9.dp))
                            .spatialHoverEffect(SpatialHoverStyle.Highlight)
                            .background(if (active) PlanarColors.PillActive else Color.Transparent)
                            .clickable { modeTab = idx }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = title,
                            fontSize = 11.5.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            color = if (active) PlanarColors.PillActiveContent else PlanarColors.TextSecondary,
                        )
                    }
                }
            }

            PlanarPillButton(label = "↺ 恢复默认") {
                controller.resetAllGamepadBindings()
            }
        }

        if (modeTab == 0) {
            // PICO 6DoF Presets
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PicoControlPreset.entries.forEach { preset ->
                    PlanarPillButton(
                        label = preset.label,
                        selected = controller.picoControlPreset == preset,
                    ) { controller.selectPicoControlPreset(preset) }
                }
            }
            Text(
                text = "点击任意 PICO 实体键可循环切换对应的模拟器按键（摇杆固定为方向键）：",
                fontSize = 11.sp,
                color = PlanarColors.TextMuted,
            )
            // 4x2 grid of PICO physical inputs -> mapped retro button
            PicoPhysicalInput.entries.chunked(4).forEach { rowInputs ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    rowInputs.forEach { phys ->
                        val mapped = controller.picoBindings[phys] ?: RetroActionButton.A
                        BindingChip(
                            sourceLabel = phys.label,
                            targetLabel = mapped.label,
                            capturing = false,
                            modifier = Modifier.weight(1f),
                        ) { controller.cyclePicoPhysicalBinding(phys) }
                    }
                }
            }
        } else {
            // Bluetooth Gamepad Presets
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BluetoothPadPreset.entries.forEach { preset ->
                    PlanarPillButton(
                        label = preset.label,
                        selected = controller.bluetoothPadPreset == preset,
                    ) { controller.selectBluetoothPadPreset(preset) }
                }
            }
            Text(
                text = if (controller.capturingBluetoothAction != null) {
                    "⚡ 请按下蓝牙手柄上的任意实体键，以绑定至「${controller.capturingBluetoothAction?.label}」..."
                } else {
                    "点击下方模拟器功能键后，按下蓝牙手柄实体键即可自定义录入（十字键/左摇杆固定为方向）："
                },
                fontSize = 11.sp,
                color = if (controller.capturingBluetoothAction != null) PlanarColors.AccentGold else PlanarColors.TextMuted,
            )
            // 4x2 grid of Retro actions -> bound Bluetooth keycode
            RetroActionButton.entries.chunked(4).forEach { rowActions ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    rowActions.forEach { action ->
                        val code = controller.bluetoothBindings[action] ?: 0
                        val capturing = controller.capturingBluetoothAction == action
                        BindingChip(
                            sourceLabel = action.label,
                            targetLabel = if (capturing) "请按键..." else GamepadInputMapper.keyCodeDisplayName(code),
                            capturing = capturing,
                            modifier = Modifier.weight(1f),
                        ) { controller.beginCaptureBluetoothButton(action) }
                    }
                }
            }
        }
    }
}

@Composable
private fun BindingChip(
    sourceLabel: String,
    targetLabel: String,
    capturing: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .spatialHoverEffect(SpatialHoverStyle.Highlight)
            .background(if (capturing) Color(0x55F59E0B) else Color(0x380B111E))
            .border(
                width = 1.dp,
                color = if (capturing) PlanarColors.AccentGold else PlanarColors.BorderSoft,
                shape = shape,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 7.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = sourceLabel,
            fontSize = 10.sp,
            color = PlanarColors.TextMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = targetLabel,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = if (capturing) PlanarColors.AccentGold else PlanarColors.AccentCyan,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
