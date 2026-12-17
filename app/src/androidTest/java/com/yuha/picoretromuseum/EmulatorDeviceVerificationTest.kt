package com.yuha.picoretromuseum

import android.graphics.Bitmap
import android.graphics.Color
import android.view.KeyEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yuha.picoretromuseum.emulator.PadInput
import com.yuha.picoretromuseum.emulator.RetroEmulatorEngine
import com.yuha.picoretromuseum.model.FilterMode
import com.yuha.picoretromuseum.model.PlatformType
import com.yuha.picoretromuseum.model.RetroGame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class EmulatorDeviceVerificationTest {

    @Test
    fun verifyNesFceummEndToEnd() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val engine = RetroEmulatorEngine(context).apply {
            activeFilter = FilterMode.CRISP_PIXELS
        }
        try {
            val game = RetroGame(
                id = "fc_megaman2",
                title = "洛克人 2：威利博士之谜",
                englishTitle = "Mega Man 2",
                pinyinInitials = "LKR2WLBSZM",
                isPureEnglish = false,
                platform = PlatformType.FC,
                seriesId = "megaman",
                genreId = "genre_1",
                publisherId = "pub_capcom",
                releaseYear = 1988,
                description = "",
                boxColorHex = 0xFF1E3A8A,
                accentColorHex = 0xFF38BDF8,
                cartColorHex = 0xFF1E3A8A,
            )

            engine.loadCartridge(game)
            assertTrue("Expected real NES core to load", engine.isRunningRealCore)
            assertTrue("Expected .nes ROM, got ${engine.loadedRomName}", engine.loadedRomName?.endsWith(".nes", ignoreCase = true) == true)

            // Let Mega Man 2 intro progress and skip to title screen via Start
            Thread.sleep(1500)
            pressKey(engine, KeyEvent.KEYCODE_BUTTON_START)
            Thread.sleep(1500)
            pressKey(engine, KeyEvent.KEYCODE_DPAD_DOWN)
            engine.applyInput(PadInput.BTN_A)
            Thread.sleep(600)

            assertTrue("Expected frameTick > 100, got ${engine.frameTick}", engine.frameTick > 100)

            val titleBmp = engine.renderFrameBitmap()
            assertEquals(256, titleBmp.width)
            assertEquals(240, titleBmp.height)
            savePng(File(context.getExternalFilesDir(null), "verify_nes.png"), titleBmp)
            assertBitmapHasRealPixels("NES Mega Man 2", titleBmp)

            // Save state persistence
            val slotInfo = engine.saveState(0, "14:30:00")
            assertNotNull("Expected NES saveState slot 0 to succeed", slotInfo)
            val stateFile = File(context.filesDir, "saves/fc_megaman2/slot_0.state")
            assertTrue("Expected NES state file > 4KB (${stateFile.length()})", stateFile.isFile && stateFile.length() > 4096)

            Thread.sleep(500)
            assertTrue("Expected NES loadState(0) to succeed", engine.loadState(0))

            // Pause freezes frameTick cleanly
            engine.isPaused = true
            Thread.sleep(120)
            val tickWhilePaused = engine.frameTick
            Thread.sleep(120)
            assertEquals("Expected frameTick to stay paused", tickWhilePaused, engine.frameTick)
            engine.isPaused = false

            engine.unloadCartridge()
            assertFalse(engine.isRunningRealCore)
        } finally {
            engine.release()
        }
    }

    @Test
    fun verifyGbaMgbaZipAndRawEndToEnd() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val engine = RetroEmulatorEngine(context).apply {
            activeFilter = FilterMode.CRISP_PIXELS
        }
        try {
            // 1. ZIP ROM: 恶魔城 晓月圆舞曲.zip
            val aria = RetroGame(
                id = "gba_aria",
                title = "恶魔城：晓月圆舞曲",
                englishTitle = "Castlevania: Aria of Sorrow",
                pinyinInitials = "EMCXYWQ",
                isPureEnglish = false,
                platform = PlatformType.GBA,
                seriesId = "castlevania",
                genreId = "genre_1",
                publisherId = "pub_konami",
                releaseYear = 2003,
                description = "",
                boxColorHex = 0xFF581C87,
                accentColorHex = 0xFFEF4444,
                cartColorHex = 0xFF581C87,
            )

            engine.loadCartridge(aria)
            assertTrue("Expected real GBA core to load for Aria zip", engine.isRunningRealCore)
            assertTrue(
                "Expected unzipped Castlevania ROM, got ${engine.loadedRomName}",
                engine.loadedRomName?.contains("Castlevania", ignoreCase = true) == true,
            )

            // Wait past GBA BIOS + Konami logo into title screen
            Thread.sleep(2800)
            pressKey(engine, KeyEvent.KEYCODE_BUTTON_START)
            Thread.sleep(2000)
            pressKey(engine, KeyEvent.KEYCODE_BUTTON_A)
            Thread.sleep(1200)
            assertTrue("Expected Aria frameTick > 150, got ${engine.frameTick}", engine.frameTick > 150)

            val ariaBmp = engine.renderFrameBitmap()
            assertEquals(240, ariaBmp.width)
            assertEquals(160, ariaBmp.height)
            savePng(File(context.getExternalFilesDir(null), "verify_gba_aria.png"), ariaBmp)
            assertBitmapHasRealPixels("GBA Aria", ariaBmp)

            val ariaSlot = engine.saveState(0, "14:31:00")
            assertNotNull("Expected GBA saveState slot 0 to succeed", ariaSlot)
            val ariaStateFile = File(context.filesDir, "saves/gba_aria/slot_0.state")
            assertTrue("Expected GBA state file > 16KB (${ariaStateFile.length()})", ariaStateFile.isFile && ariaStateFile.length() > 16384)

            Thread.sleep(500)
            assertTrue("Expected GBA loadState(0) to succeed", engine.loadState(0))
            engine.unloadCartridge()

            // 2. Raw .gba ROM: 洛克人Z4
            val zero4 = RetroGame(
                id = "gba_z4",
                title = "洛克人Z4",
                englishTitle = "Mega Man Zero 4",
                pinyinInitials = "LKRZ4",
                isPureEnglish = false,
                platform = PlatformType.GBA,
                seriesId = "megaman",
                genreId = "genre_1",
                publisherId = "pub_capcom",
                releaseYear = 2005,
                description = "",
                boxColorHex = 0xFF1E3A8A,
                accentColorHex = 0xFF38BDF8,
                cartColorHex = 0xFF1E3A8A,
            )

            engine.loadCartridge(zero4)
            assertTrue("Expected real GBA core to load for Zero 4", engine.isRunningRealCore)
            assertTrue(
                "Expected Zero 4 ROM, got ${engine.loadedRomName}",
                engine.loadedRomName?.contains("洛克人Z4") == true,
            )

            // Wait past Capcom / Inti Creates splash into title screen
            Thread.sleep(3000)
            pressKey(engine, KeyEvent.KEYCODE_BUTTON_START)
            Thread.sleep(1800)
            pressKey(engine, KeyEvent.KEYCODE_BUTTON_START)
            Thread.sleep(1200)
            assertTrue("Expected Zero 4 frameTick > 150, got ${engine.frameTick}", engine.frameTick > 150)

            val z4Bmp = engine.renderFrameBitmap()
            assertEquals(240, z4Bmp.width)
            assertEquals(160, z4Bmp.height)
            savePng(File(context.getExternalFilesDir(null), "verify_gba_z4.png"), z4Bmp)
            assertBitmapHasRealPixels("GBA Zero 4", z4Bmp)

            engine.unloadCartridge()
            assertFalse(engine.isRunningRealCore)
        } finally {
            engine.release()
        }
    }

    private fun pressKey(engine: RetroEmulatorEngine, keyCode: Int) {
        engine.inputMapper.onKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        Thread.sleep(80)
        engine.inputMapper.onKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
    }

    private fun assertBitmapHasRealPixels(label: String, bmp: Bitmap) {
        val colors = HashSet<Int>()
        var nonBlack = 0
        for (y in 0 until bmp.height step 2) {
            for (x in 0 until bmp.width step 2) {
                val px = bmp.getPixel(x, y)
                colors.add(px)
                if (Color.red(px) > 12 || Color.green(px) > 12 || Color.blue(px) > 12) {
                    nonBlack++
                }
            }
        }
        assertTrue("$label expected >3 distinct colors, got ${colors.size}", colors.size > 3)
        assertTrue("$label expected >500 non-black sampled pixels, got $nonBlack", nonBlack > 500)
    }

    private fun savePng(file: File, bmp: Bitmap) {
        file.parentFile?.mkdirs()
        file.outputStream().use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
    }
}
