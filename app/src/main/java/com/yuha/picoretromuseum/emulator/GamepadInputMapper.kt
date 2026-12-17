package com.yuha.picoretromuseum.emulator

import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import com.pico.spatial.tracking.controller.ControllerActionData
import java.util.concurrent.atomic.AtomicInteger

enum class QuickPanelPadAction {
    UP,
    DOWN,
    LEFT,
    RIGHT,
    CONFIRM,
    BACK,
    TOGGLE_PANEL,
}

enum class RetroActionButton(val label: String, val bit: Int) {
    A("A 确认", GamepadInputMapper.BIT_A),
    B("B 返回/跳", GamepadInputMapper.BIT_B),
    X("X 动作", GamepadInputMapper.BIT_X),
    Y("Y 动作", GamepadInputMapper.BIT_Y),
    L("L 肩键", GamepadInputMapper.BIT_L),
    R("R 肩键", GamepadInputMapper.BIT_R),
    START("START 开始", GamepadInputMapper.BIT_START),
    SELECT("SELECT 投币", GamepadInputMapper.BIT_SELECT),
}

enum class PicoPhysicalInput(val label: String) {
    RIGHT_A("右手 A"),
    RIGHT_B("右手 B"),
    LEFT_X("左手 X"),
    LEFT_Y("左手 Y"),
    LEFT_TRIGGER("左扳机"),
    RIGHT_TRIGGER("右扳机"),
    LEFT_GRIP("左侧键"),
    RIGHT_GRIP("右侧键"),
}

enum class PicoControlPreset(val label: String, val summary: String) {
    STANDARD("经典默认", "A/B/X/Y 直映 · 侧键=Select/Start · 扳机=L/R"),
    NINTENDO_SWAP("任天堂反转", "A↔B 互换 · X↔Y 互换 · 适合任系掌机"),
    TRIGGER_ACTION("扳机动作", "右扳机=A · 左扳机=B · A/B=L/R"),
}

enum class BluetoothPadPreset(val label: String, val summary: String) {
    NINTENDO("任天堂直连", "实体 A→A · B→B · X→X · Y→Y"),
    XBOX_PS("Xbox / PS 习惯", "实体 A↔B 互换 · X↔Y 互换"),
}

/**
 * Maps Android physical gamepads, PICO controllers, keyboard test keys, and virtual HUD PadInput
 * into 16-bit libretro RETRO_DEVICE_JOYPAD_MASK bitfields, plus Quick Panel focus navigation.
 */
class GamepadInputMapper {
    companion object {
        // Exact bit indices from libretro.h RETRO_DEVICE_ID_JOYPAD_*
        const val BIT_B = 1 shl 0
        const val BIT_Y = 1 shl 1
        const val BIT_SELECT = 1 shl 2
        const val BIT_START = 1 shl 3
        const val BIT_UP = 1 shl 4
        const val BIT_DOWN = 1 shl 5
        const val BIT_LEFT = 1 shl 6
        const val BIT_RIGHT = 1 shl 7
        const val BIT_A = 1 shl 8
        const val BIT_X = 1 shl 9
        const val BIT_L = 1 shl 10
        const val BIT_R = 1 shl 11

        private const val AXIS_DEADZONE = 0.25f
        private const val TRIGGER_THRESHOLD = 0.50f
        private const val VIRTUAL_PULSE_FRAMES = 6

        fun defaultPicoBindings(preset: PicoControlPreset = PicoControlPreset.STANDARD): Map<PicoPhysicalInput, RetroActionButton> =
            when (preset) {
                PicoControlPreset.STANDARD -> mapOf(
                    PicoPhysicalInput.RIGHT_A to RetroActionButton.A,
                    PicoPhysicalInput.RIGHT_B to RetroActionButton.B,
                    PicoPhysicalInput.LEFT_X to RetroActionButton.X,
                    PicoPhysicalInput.LEFT_Y to RetroActionButton.Y,
                    PicoPhysicalInput.LEFT_TRIGGER to RetroActionButton.L,
                    PicoPhysicalInput.RIGHT_TRIGGER to RetroActionButton.R,
                    PicoPhysicalInput.LEFT_GRIP to RetroActionButton.SELECT,
                    PicoPhysicalInput.RIGHT_GRIP to RetroActionButton.START,
                )
                PicoControlPreset.NINTENDO_SWAP -> mapOf(
                    PicoPhysicalInput.RIGHT_A to RetroActionButton.B,
                    PicoPhysicalInput.RIGHT_B to RetroActionButton.A,
                    PicoPhysicalInput.LEFT_X to RetroActionButton.Y,
                    PicoPhysicalInput.LEFT_Y to RetroActionButton.X,
                    PicoPhysicalInput.LEFT_TRIGGER to RetroActionButton.L,
                    PicoPhysicalInput.RIGHT_TRIGGER to RetroActionButton.R,
                    PicoPhysicalInput.LEFT_GRIP to RetroActionButton.SELECT,
                    PicoPhysicalInput.RIGHT_GRIP to RetroActionButton.START,
                )
                PicoControlPreset.TRIGGER_ACTION -> mapOf(
                    PicoPhysicalInput.RIGHT_A to RetroActionButton.R,
                    PicoPhysicalInput.RIGHT_B to RetroActionButton.L,
                    PicoPhysicalInput.LEFT_X to RetroActionButton.X,
                    PicoPhysicalInput.LEFT_Y to RetroActionButton.Y,
                    PicoPhysicalInput.LEFT_TRIGGER to RetroActionButton.B,
                    PicoPhysicalInput.RIGHT_TRIGGER to RetroActionButton.A,
                    PicoPhysicalInput.LEFT_GRIP to RetroActionButton.SELECT,
                    PicoPhysicalInput.RIGHT_GRIP to RetroActionButton.START,
                )
            }

        fun defaultBluetoothBindings(preset: BluetoothPadPreset = BluetoothPadPreset.NINTENDO): Map<RetroActionButton, Int> =
            when (preset) {
                BluetoothPadPreset.NINTENDO -> mapOf(
                    RetroActionButton.A to KeyEvent.KEYCODE_BUTTON_A,
                    RetroActionButton.B to KeyEvent.KEYCODE_BUTTON_B,
                    RetroActionButton.X to KeyEvent.KEYCODE_BUTTON_X,
                    RetroActionButton.Y to KeyEvent.KEYCODE_BUTTON_Y,
                    RetroActionButton.L to KeyEvent.KEYCODE_BUTTON_L1,
                    RetroActionButton.R to KeyEvent.KEYCODE_BUTTON_R1,
                    RetroActionButton.START to KeyEvent.KEYCODE_BUTTON_START,
                    RetroActionButton.SELECT to KeyEvent.KEYCODE_BUTTON_SELECT,
                )
                BluetoothPadPreset.XBOX_PS -> mapOf(
                    RetroActionButton.A to KeyEvent.KEYCODE_BUTTON_B,
                    RetroActionButton.B to KeyEvent.KEYCODE_BUTTON_A,
                    RetroActionButton.X to KeyEvent.KEYCODE_BUTTON_Y,
                    RetroActionButton.Y to KeyEvent.KEYCODE_BUTTON_X,
                    RetroActionButton.L to KeyEvent.KEYCODE_BUTTON_L1,
                    RetroActionButton.R to KeyEvent.KEYCODE_BUTTON_R1,
                    RetroActionButton.START to KeyEvent.KEYCODE_BUTTON_START,
                    RetroActionButton.SELECT to KeyEvent.KEYCODE_BUTTON_SELECT,
                )
            }

        fun keyCodeDisplayName(keyCode: Int): String = when (keyCode) {
            KeyEvent.KEYCODE_BUTTON_A -> "手柄 A"
            KeyEvent.KEYCODE_BUTTON_B -> "手柄 B"
            KeyEvent.KEYCODE_BUTTON_X -> "手柄 X"
            KeyEvent.KEYCODE_BUTTON_Y -> "手柄 Y"
            KeyEvent.KEYCODE_BUTTON_L1 -> "L1 肩键"
            KeyEvent.KEYCODE_BUTTON_R1 -> "R1 肩键"
            KeyEvent.KEYCODE_BUTTON_L2 -> "L2 扳机"
            KeyEvent.KEYCODE_BUTTON_R2 -> "R2 扳机"
            KeyEvent.KEYCODE_BUTTON_THUMBL -> "L3 压杆"
            KeyEvent.KEYCODE_BUTTON_THUMBR -> "R3 压杆"
            KeyEvent.KEYCODE_BUTTON_START -> "START"
            KeyEvent.KEYCODE_BUTTON_SELECT -> "SELECT"
            else -> KeyEvent.keyCodeToString(keyCode).removePrefix("KEYCODE_")
        }
    }

    @Volatile
    var picoBindings: Map<PicoPhysicalInput, RetroActionButton> = defaultPicoBindings(PicoControlPreset.STANDARD)

    @Volatile
    var bluetoothBindings: Map<RetroActionButton, Int> = defaultBluetoothBindings(BluetoothPadPreset.NINTENDO)

    @Volatile
    var pendingBluetoothCapture: RetroActionButton? = null

    @Volatile
    var onBluetoothKeyCaptured: ((RetroActionButton, Int) -> Unit)? = null

    private val physicalMask = AtomicInteger(0)
    private val axisMask = AtomicInteger(0)
    private val picoControllerMask = AtomicInteger(0)

    private val virtualLock = Any()
    private val virtualTtl = IntArray(16)

    fun clearAll() {
        physicalMask.set(0)
        axisMask.set(0)
        picoControllerMask.set(0)
        synchronized(virtualLock) {
            virtualTtl.fill(0)
        }
    }

    /**
     * Maps PICO native 6DoF left & right controllers directly into libretro joypad bits:
     * - Left Grip (侧键) -> SELECT (Arcade: Coin / 投币)
     * - Right Grip (侧键) -> START (Arcade: 1P Start / 1P 开始)
     * - A/B/X/Y -> A/B/X/Y (Arcade 6-button: A/B/C/D)
     * - Left/Right Trigger (扳机键) -> L/R (Arcade 6-button: E/F)
     * - Left/Right Thumbsticks -> D-Pad Up/Down/Left/Right
     */
    fun onPicoControllerAction(data: ControllerActionData) {
        var mask = 0
        val left = data.left
        val right = data.right

        val pb = picoBindings
        if (left != null) {
            val stick = left.thumbstickValue
            if (stick.x < -AXIS_DEADZONE) mask = mask or BIT_LEFT
            if (stick.x > AXIS_DEADZONE) mask = mask or BIT_RIGHT
            if (stick.y > AXIS_DEADZONE) mask = mask or BIT_UP
            if (stick.y < -AXIS_DEADZONE) mask = mask or BIT_DOWN
            if (left.xButtonPressed) mask = mask or (pb[PicoPhysicalInput.LEFT_X]?.bit ?: BIT_X)
            if (left.yButtonPressed) mask = mask or (pb[PicoPhysicalInput.LEFT_Y]?.bit ?: BIT_Y)
            if (left.gripPressed || left.gripValue > TRIGGER_THRESHOLD) {
                mask = mask or (pb[PicoPhysicalInput.LEFT_GRIP]?.bit ?: BIT_SELECT)
            }
            if (left.triggerPressed || left.triggerValue > TRIGGER_THRESHOLD) {
                mask = mask or (pb[PicoPhysicalInput.LEFT_TRIGGER]?.bit ?: BIT_L)
            }
        }
        if (right != null) {
            val rStick = right.thumbstickValue
            if (rStick.x < -AXIS_DEADZONE) mask = mask or BIT_LEFT
            if (rStick.x > AXIS_DEADZONE) mask = mask or BIT_RIGHT
            if (rStick.y > AXIS_DEADZONE) mask = mask or BIT_UP
            if (rStick.y < -AXIS_DEADZONE) mask = mask or BIT_DOWN
            if (right.aButtonPressed) mask = mask or (pb[PicoPhysicalInput.RIGHT_A]?.bit ?: BIT_A)
            if (right.bButtonPressed) mask = mask or (pb[PicoPhysicalInput.RIGHT_B]?.bit ?: BIT_B)
            if (right.gripPressed || right.gripValue > TRIGGER_THRESHOLD) {
                mask = mask or (pb[PicoPhysicalInput.RIGHT_GRIP]?.bit ?: BIT_START)
            }
            if (right.triggerPressed || right.triggerValue > TRIGGER_THRESHOLD) {
                mask = mask or (pb[PicoPhysicalInput.RIGHT_TRIGGER]?.bit ?: BIT_R)
            }
        }
        picoControllerMask.set(mask)
    }

    /**
     * Handles physical gamepad / keyboard events. Returns true if the key was mapped for gameplay.
     */
    fun onKeyEvent(event: KeyEvent): Boolean {
        val captureTarget = pendingBluetoothCapture
        if (captureTarget != null && event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            val code = event.keyCode
            if (code != KeyEvent.KEYCODE_BACK && code != KeyEvent.KEYCODE_HOME && code != KeyEvent.KEYCODE_VOLUME_UP && code != KeyEvent.KEYCODE_VOLUME_DOWN) {
                pendingBluetoothCapture = null
                onBluetoothKeyCaptured?.invoke(captureTarget, code)
                return true
            }
        }
        val bit = mapKeyCodeToLibretroBit(event.keyCode) ?: return false
        when (event.action) {
            KeyEvent.ACTION_DOWN -> updateBit(physicalMask, bit, pressed = true)
            KeyEvent.ACTION_UP -> updateBit(physicalMask, bit, pressed = false)
            else -> Unit
        }
        return true
    }

    fun onMotionEvent(event: MotionEvent): Boolean {
        val source = event.source
        val isGamepadOrJoystick =
            (source and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD ||
                (source and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK ||
                (source and InputDevice.SOURCE_DPAD) == InputDevice.SOURCE_DPAD
        if (!isGamepadOrJoystick) return false

        val hatX = event.getAxisValue(MotionEvent.AXIS_HAT_X)
        val hatY = event.getAxisValue(MotionEvent.AXIS_HAT_Y)
        val stickX = event.getAxisValue(MotionEvent.AXIS_X)
        val stickY = event.getAxisValue(MotionEvent.AXIS_Y)
        val lTrigger = event.getAxisValue(MotionEvent.AXIS_LTRIGGER)
        val rTrigger = event.getAxisValue(MotionEvent.AXIS_RTRIGGER)

        var mask = 0
        if (hatX < -AXIS_DEADZONE || stickX < -AXIS_DEADZONE) mask = mask or BIT_LEFT
        if (hatX > AXIS_DEADZONE || stickX > AXIS_DEADZONE) mask = mask or BIT_RIGHT
        if (hatY < -AXIS_DEADZONE || stickY < -AXIS_DEADZONE) mask = mask or BIT_UP
        if (hatY > AXIS_DEADZONE || stickY > AXIS_DEADZONE) mask = mask or BIT_DOWN
        if (lTrigger > TRIGGER_THRESHOLD) mask = mask or BIT_L
        if (rTrigger > TRIGGER_THRESHOLD) mask = mask or BIT_R

        axisMask.set(mask)
        return true
    }

    /**
     * Triggers a short pulse for virtual HUD / 3D controller buttons so tap clicks register cleanly.
     */
    fun pulseVirtualInput(input: PadInput) {
        val bitIndex = when (input) {
            PadInput.LEFT -> 6
            PadInput.RIGHT -> 7
            PadInput.UP -> 4
            PadInput.DOWN -> 5
            PadInput.BTN_A -> 8
            PadInput.BTN_B -> 0
            PadInput.NONE -> return
        }
        synchronized(virtualLock) {
            virtualTtl[bitIndex] = VIRTUAL_PULSE_FRAMES
        }
    }

    fun pulseStartButton() {
        synchronized(virtualLock) {
            virtualTtl[3] = VIRTUAL_PULSE_FRAMES
        }
    }

    /**
     * Returns the active combined 16-bit mask and advances virtual button hold TTL by 1 frame.
     */
    fun pollAndTickFrame(): Int {
        var virtualMask = 0
        synchronized(virtualLock) {
            for (i in virtualTtl.indices) {
                if (virtualTtl[i] > 0) {
                    virtualMask = virtualMask or (1 shl i)
                    virtualTtl[i]--
                }
            }
        }
        return physicalMask.get() or axisMask.get() or picoControllerMask.get() or virtualMask
    }

    private fun updateBit(target: AtomicInteger, bit: Int, pressed: Boolean) {
        while (true) {
            val prev = target.get()
            val next = if (pressed) prev or bit else prev and bit.inv()
            if (target.compareAndSet(prev, next)) return
        }
    }

    private fun mapKeyCodeToLibretroBit(keyCode: Int): Int? {
        bluetoothBindings.entries.firstOrNull { it.value == keyCode }?.let { return it.key.bit }
        return when (keyCode) {
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_W -> BIT_UP
            KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_S -> BIT_DOWN
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_A -> BIT_LEFT
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_D -> BIT_RIGHT

            KeyEvent.KEYCODE_X, KeyEvent.KEYCODE_K -> BIT_A
            KeyEvent.KEYCODE_Z, KeyEvent.KEYCODE_J -> BIT_B
            KeyEvent.KEYCODE_BUTTON_THUMBL, KeyEvent.KEYCODE_Q -> BIT_L
            KeyEvent.KEYCODE_BUTTON_THUMBR, KeyEvent.KEYCODE_E -> BIT_R
            KeyEvent.KEYCODE_ENTER -> BIT_START
            KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_SHIFT_RIGHT -> BIT_SELECT

            else -> null
        }
    }

    /**
     * Returns true when the user presses the dedicated Quick Panel toggle key
     * (Guide/Home mode button, Menu button, F1, or Select+Start / L1+R1 chord).
     */
    fun isQuickPanelToggleEvent(event: KeyEvent): Boolean {
        if (event.action != KeyEvent.ACTION_DOWN || event.repeatCount > 0) return false
        val code = event.keyCode
        if (code == KeyEvent.KEYCODE_BUTTON_MODE ||
            code == KeyEvent.KEYCODE_MENU ||
            code == KeyEvent.KEYCODE_F1
        ) {
            return true
        }
        val mask = physicalMask.get()
        if ((code == KeyEvent.KEYCODE_BUTTON_START && (mask and BIT_SELECT) != 0) ||
            (code == KeyEvent.KEYCODE_BUTTON_SELECT && (mask and BIT_START) != 0)
        ) {
            return true
        }
        return false
    }

    fun mapKeyCodeToQuickPanelAction(keyCode: Int): QuickPanelPadAction? = when (keyCode) {
        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_W -> QuickPanelPadAction.UP
        KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_S -> QuickPanelPadAction.DOWN
        KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_A -> QuickPanelPadAction.LEFT
        KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_D -> QuickPanelPadAction.RIGHT
        KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_DPAD_CENTER -> QuickPanelPadAction.CONFIRM
        KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE -> QuickPanelPadAction.BACK
        KeyEvent.KEYCODE_BUTTON_MODE, KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_F1 -> QuickPanelPadAction.TOGGLE_PANEL
        else -> null
    }
}
