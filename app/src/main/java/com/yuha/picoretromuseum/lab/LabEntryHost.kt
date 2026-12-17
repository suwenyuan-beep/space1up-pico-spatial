package com.yuha.picoretromuseum.lab

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.platform.ability.UpperLimbRenderMode
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator
import com.pico.spatial.ui.platform.containers.StageStyle
import com.pico.spatial.ui.platform.containers.openStage
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private const val TAG = "LabEntryHost"

/**
 * Non-intrusive wrapper around the untouched main app DefaultWindowContainer:
 * - Leaves SharedMuseumScreen 100% unmodified.
 * - On cold launch (userExitedLab == false), defers mounting the heavy 10-bay showcase wall and
 *   automatically opens Zoom & Zero-G Lab Stage with retry polling so the looping warp starts immediately.
 * - Restores the untouched main app UI once the user explicitly clicks "退出 Lab ✕".
 */
@Composable
fun LabEntryHost(content: @Composable () -> Unit) {
    val navigator = LocalSpatialNavigator.current
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    suspend fun tryOpenLabStage(reason: String) {
        Log.i(TAG, "Attempting openStage($ZOOM_ZEROG_LAB_STAGE_ID) reason=$reason")
        runCatching {
            navigator.openStage(
                ZOOM_ZEROG_LAB_STAGE_ID,
                style = StageStyle.Mixed,
                upperLimbRenderMode = UpperLimbRenderMode.Visible,
            )
        }.onSuccess {
            Log.i(TAG, "openStage($ZOOM_ZEROG_LAB_STAGE_ID) returned normally (reason=$reason)")
        }.onFailure { err ->
            Log.w(TAG, "openStage($ZOOM_ZEROG_LAB_STAGE_ID) failed (reason=$reason)", err)
        }
    }

    val openLabStage: () -> Unit = {
        LabSessionBridge.userExitedLab = false
        scope.launch {
            tryOpenLabStage("manual_or_broadcast")
        }
    }

    // Auto-enter Zoom & Zero-G Lab on startup, retrying cleanly until Stage attaches
    LaunchedEffect(LabSessionBridge.isLabStageActive, LabSessionBridge.userExitedLab) {
        if (!LabSessionBridge.isLabStageActive && !LabSessionBridge.userExitedLab) {
            delay(600L)
            var attempt = 1
            while (isActive && !LabSessionBridge.isLabStageActive && !LabSessionBridge.userExitedLab) {
                tryOpenLabStage("auto_boot_attempt_$attempt")
                attempt++
                delay(1500L)
            }
        }
    }

    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                val cmd = intent?.getStringExtra("cmd")
                if (cmd == "open_lab") {
                    openLabStage()
                }
            }
        }
        runCatching {
            context.registerReceiver(receiver, IntentFilter(LAB_BROADCAST_ACTION), Context.RECEIVER_EXPORTED)
        }
        onDispose {
            runCatching { context.unregisterReceiver(receiver) }
        }
    }

    if (LabSessionBridge.isLabStageActive) {
        Box(modifier = Modifier.size(0.dp))
        return
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (LabSessionBridge.userExitedLab) {
            content()
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xCC090D16)),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(24.dp))
                        .background(Color(0xE60F172A))
                        .border(1.5.dp, Color(0xFF38BDF8), RoundedCornerShape(24.dp))
                        .clickable(onClick = openLabStage)
                        .padding(horizontal = 28.dp, vertical = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "🧪 正在启动 Zoom & Zero-G Lab 自动循环演示…",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFE0F2FE),
                    )
                    Text(
                        text = "即将自动进入全空间 MR 视图并循环播放正向穿梭 ⇄ 逆向倒吸返回",
                        fontSize = 13.sp,
                        color = Color(0xFF94A3B8),
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 14.dp, end = 16.dp)
                .clip(RoundedCornerShape(99.dp))
                .background(Color(0xD90F172A))
                .border(1.4.dp, Color(0xFF38BDF8), RoundedCornerShape(99.dp))
                .clickable(onClick = openLabStage)
                .padding(horizontal = 14.dp, vertical = 7.dp),
        ) {
            Text(
                text = "🧪 Zoom & Zero-G Lab",
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFFE0F2FE),
            )
        }
    }
}
