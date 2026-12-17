package com.yuha.picoretromuseum.platform

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.view.KeyEvent
import android.view.MotionEvent
import com.pico.spatial.ui.platform.stub.SpatialLaunchActivity

class LaunchActivity : SpatialLaunchActivity() {
    companion object {
        const val REQ_PICO_TRACKING_PERMISSIONS = 1001
        val PICO_TRACKING_PERMISSIONS = arrayOf(
            "com.picovr.permission.HAND_TRACKING",
            "com.picovr.permission.SPATIAL_DATA",
        )

        fun isHandTrackingGranted(context: Context): Boolean = runCatching {
            context.checkSelfPermission("com.picovr.permission.HAND_TRACKING") == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)

        fun missingTrackingPermissions(context: Context): Array<String> =
            PICO_TRACKING_PERMISSIONS.filter { perm ->
                runCatching { context.checkSelfPermission(perm) != PackageManager.PERMISSION_GRANTED }.getOrDefault(true)
            }.toTypedArray()

        fun findActivity(context: Context): Activity? {
            var ctx: Context? = context
            var depth = 0
            while (ctx != null && depth < 12) {
                if (ctx is Activity) return ctx
                ctx = (ctx as? ContextWrapper)?.baseContext
                depth++
            }
            return null
        }

        fun openAppPermissionSettings(context: Context) {
            runCatching {
                val intent = Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", context.packageName, null),
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
            }
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val controller = SpatialApplication.controller(applicationContext)
        val emulator = controller.emulator

        if (emulator.activeGame != null && emulator.inputMapper.isQuickPanelToggleEvent(event)) {
            controller.toggleInGameQuickPanel()
            return true
        }

        if (controller.inGameMenuOpen) {
            if (event.action == KeyEvent.ACTION_DOWN) {
                val action = emulator.inputMapper.mapKeyCodeToQuickPanelAction(event.keyCode)
                if (action != null) {
                    controller.dispatchQuickPanelPadAction(action)
                    return true
                }
            } else if (event.action == KeyEvent.ACTION_UP &&
                emulator.inputMapper.mapKeyCodeToQuickPanelAction(event.keyCode) != null
            ) {
                return true
            }
        }

        if (controller.capturingBluetoothAction != null && emulator.inputMapper.onKeyEvent(event)) {
            return true
        }
        if (emulator.isRunningRealCore &&
            (!emulator.isPaused || event.action == KeyEvent.ACTION_UP) &&
            emulator.inputMapper.onKeyEvent(event)
        ) {
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        val controller = SpatialApplication.controller(applicationContext)
        val emulator = controller.emulator
        if (controller.inGameMenuOpen) {
            return true
        }
        if (emulator.isRunningRealCore &&
            !emulator.isPaused &&
            emulator.inputMapper.onMotionEvent(event)
        ) {
            return true
        }
        return super.dispatchGenericMotionEvent(event)
    }
}
