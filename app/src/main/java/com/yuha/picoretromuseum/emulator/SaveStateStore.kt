package com.yuha.picoretromuseum.emulator

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.yuha.picoretromuseum.model.RetroGame
import com.yuha.picoretromuseum.model.SaveSlotInfo
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

/**
 * Persists real libretro save states (6 slots per game) and battery SRAM files in app filesDir.
 */
class SaveStateStore(private val context: Context) {
    companion object {
        private const val TAG = "SaveStateStore"
        private const val SLOT_COUNT = 6
    }

    fun systemDirectory(): File = File(context.filesDir, "libretro/system").apply { mkdirs() }

    fun saveDirectory(): File = File(context.filesDir, "libretro/saves").apply { mkdirs() }

    private fun gameDir(gameId: String): File {
        val safeId = gameId.replace(Regex("[^A-Za-z0-9_.-]"), "_")
        return File(context.filesDir, "saves/$safeId").apply { mkdirs() }
    }

    fun saveThumbnail(game: RetroGame, slotIndex: Int, bitmap: Bitmap?): String? {
        if (bitmap == null || bitmap.isRecycled) return null
        val idx = slotIndex.coerceIn(0, SLOT_COUNT - 1)
        val dir = gameDir(game.id)
        val thumbFile = File(dir, "slot_$idx.png")
        return runCatching {
            val scaled = if (bitmap.width > 160 || bitmap.height > 120) {
                Bitmap.createScaledBitmap(bitmap, 160, 120, false)
            } else {
                bitmap
            }
            FileOutputStream(thumbFile).use { out ->
                scaled.compress(Bitmap.CompressFormat.PNG, 90, out)
            }
            if (scaled !== bitmap) scaled.recycle()
            thumbFile.absolutePath
        }.onFailure { err ->
            Log.e(TAG, "Failed to save thumbnail for slot $idx (${game.id})", err)
        }.getOrNull()
    }

    fun saveSlot(game: RetroGame, slotIndex: Int, info: SaveSlotInfo, stateBytes: ByteArray): Boolean {
        val idx = slotIndex.coerceIn(0, SLOT_COUNT - 1)
        val dir = gameDir(game.id)
        return runCatching {
            val stateFile = File(dir, "slot_$idx.state")
            stateFile.writeBytes(stateBytes)

            val metaJson = JSONObject().apply {
                put("slotIndex", idx)
                put("savedAtLabel", info.savedAtLabel)
                put("frameSummary", info.frameSummary)
                put("paletteSeed", info.paletteSeed)
                put("tickSnapshot", info.tickSnapshot)
                put("playerScoreSnapshot", info.playerScoreSnapshot)
                if (!info.thumbnailPath.isNullOrBlank()) {
                    put("thumbnailPath", info.thumbnailPath)
                }
            }
            File(dir, "slot_$idx.meta").writeText(metaJson.toString())
            true
        }.onFailure { err ->
            Log.e(TAG, "Failed to persist slot $idx for ${game.id}", err)
        }.getOrDefault(false)
    }

    fun loadSlotBytes(game: RetroGame, slotIndex: Int): ByteArray? {
        val idx = slotIndex.coerceIn(0, SLOT_COUNT - 1)
        val stateFile = File(gameDir(game.id), "slot_$idx.state")
        if (!stateFile.isFile) return null
        return runCatching { stateFile.readBytes() }
            .onFailure { Log.e(TAG, "Failed to read slot $idx for ${game.id}", it) }
            .getOrNull()
    }

    fun loadAllSlotMetadata(game: RetroGame): Array<SaveSlotInfo?> {
        val result = arrayOfNulls<SaveSlotInfo>(SLOT_COUNT)
        val dir = gameDir(game.id)
        for (idx in 0 until SLOT_COUNT) {
            val stateFile = File(dir, "slot_$idx.state")
            val metaFile = File(dir, "slot_$idx.meta")
            if (!stateFile.isFile || !metaFile.isFile) continue
            runCatching {
                val obj = JSONObject(metaFile.readText())
                val thumbFile = File(dir, "slot_$idx.png")
                val resolvedThumb = obj.optString("thumbnailPath", "").takeIf { it.isNotBlank() && File(it).isFile }
                    ?: thumbFile.takeIf { it.isFile }?.absolutePath
                result[idx] = SaveSlotInfo(
                    slotIndex = idx,
                    savedAtLabel = obj.optString("savedAtLabel", "--:--:--"),
                    frameSummary = obj.optString("frameSummary", "${game.platform.shortCode} · SAVED"),
                    paletteSeed = obj.optLong("paletteSeed", game.boxColorHex),
                    tickSnapshot = obj.optInt("tickSnapshot", 0),
                    playerScoreSnapshot = obj.optInt("playerScoreSnapshot", 0),
                    thumbnailPath = resolvedThumb,
                )
            }
        }
        return result
    }

    fun saveSram(game: RetroGame, sramBytes: ByteArray) {
        if (sramBytes.isEmpty()) return
        runCatching {
            File(gameDir(game.id), "battery.srm").writeBytes(sramBytes)
        }.onFailure { err ->
            Log.e(TAG, "Failed to write SRAM for ${game.id}", err)
        }
    }

    fun loadSram(game: RetroGame): ByteArray? {
        val file = File(gameDir(game.id), "battery.srm")
        if (!file.isFile) return null
        return runCatching { file.readBytes() }.getOrNull()
    }
}
