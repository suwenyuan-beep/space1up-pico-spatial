package com.yuha.picoretromuseum.lab

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

const val ZOOM_ZEROG_LAB_STAGE_ID = "ZoomZeroGLabStage"
const val LAB_BROADCAST_ACTION = "com.yuha.picoretromuseum.LAB_ACTION"

object LabSessionBridge {
    var isLabStageActive by mutableStateOf(false)
    var userExitedLab by mutableStateOf(false)
}

enum class LabLayer(
    val levelNumber: Int,
    val titleZh: String,
    val subtitleZh: String,
) {
    L1_CONSOLES(1, "L1 实体硬件展厅", "8 台经典主机 + 3 件全局实体藏品"),
    L2_PROPS(2, "L2 主机内部实体徽标与道具", "240° 三层景深雕塑与立体金属标牌"),
    L3_CARTS(3, "L3 无重力实体盒卡星海", "自由散落漂浮 · 可轻推 / 抓取 / 漫游"),
}

enum class WarpDirection(val sign: Int) {
    FORWARD(1),
    REVERSE(-1),
}

data class LabTelemetrySnapshot(
    val fps: Float = 90f,
    val avgFrameMs: Float = 11.1f,
    val p95FrameMs: Float = 11.1f,
    val particleUpdateMs: Float = 0f,
    val physicsUpdateMs: Float = 0f,
    val lod0EntityCount: Int = 11,
    val activeParticleCount: Int = 0,
    val lod1StarCount: Int = 0,
    val batchDrawCalls: Int = 1,
    val pssMb: Float = 0f,
    val javaHeapMb: Float = 0f,
    val isWarping: Boolean = false,
    val warpPhaseLabel: String = "静谧把玩态 (0 ms 粒子开销)",
    val activeScaleLabel: String = "",
    val lastGestureHint: String = "轻推物体 / 单手抓转 / 双手拉大>2.2x穿入 / 空白处双手收拢返回",
    val soakRunning: Boolean = false,
    val soakCompletedCycles: Int = 0,
    val soakTargetCycles: Int = 0,
    val zoneLabel: String = "展区 A-C",
)

class LabControlState {
    var currentLayer by mutableStateOf(LabLayer.L1_CONSOLES)
    var selectedConsoleName by mutableStateOf("NES / Famicom")
    var particleCount by mutableIntStateOf(1200) // 600, 1000, 1200, 1500
    var streakMultiplier by mutableFloatStateOf(1.25f) // 0.7f, 1.0f, 1.25f, 1.6f, 2.2f
    var warpDurationSec by mutableFloatStateOf(1.80f) // 1.2f, 1.8f, 2.4f
    var stressCartCount by mutableIntStateOf(36) // 24, 36, 48, 64
    var autoLoopWarp by mutableStateOf(true)
    var hudVisible by mutableStateOf(true)
    var controlsExpanded by mutableStateOf(true)
    var telemetry by mutableStateOf(LabTelemetrySnapshot())

    // Command nonce triggers observed by the 3D spatial engine
    var pendingWarpCommand by mutableStateOf<WarpCommand?>(null)
    var pendingLayerJump by mutableStateOf<LabLayer?>(null)
    var impulseTriggerNonce by mutableIntStateOf(0)
    var resetLayoutNonce by mutableIntStateOf(0)
    var soakRequestCycles by mutableIntStateOf(0)
}

data class WarpCommand(
    val direction: WarpDirection,
    val targetLayer: LabLayer,
    val originX: Float,
    val originY: Float,
    val originZ: Float,
    val targetBodyId: String? = null,
    val nonce: Long = System.nanoTime(),
)
