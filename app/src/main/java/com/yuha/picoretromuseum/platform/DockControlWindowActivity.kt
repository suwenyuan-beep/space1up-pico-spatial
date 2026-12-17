package com.yuha.picoretromuseum.platform

import android.view.KeyEvent
import com.pico.spatial.ui.platform.stub.SpatialStubActivity

/**
 * Dedicated PICO OS Spatial Stub Activity hosting the 3D Dock Control Center
 * (`Form.Planar` freely draggable spatial window with native OS grab bar & close button).
 */
class DockControlWindowActivity : SpatialStubActivity() {
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val controller = SpatialApplication.controller(applicationContext)
        if (controller.capturingBluetoothAction != null && controller.emulator.inputMapper.onKeyEvent(event)) {
            return true
        }
        return super.dispatchKeyEvent(event)
    }
}
