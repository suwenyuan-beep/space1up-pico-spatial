package com.yuha.picoretromuseum

import com.yuha.picoretromuseum.model.AmiiboCategoryKind
import com.yuha.picoretromuseum.model.DioramaTheme
import com.yuha.picoretromuseum.model.DockedAmiiboSelection
import com.yuha.picoretromuseum.spatial3d.BundledGlbCatalog
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DioramaAssetIntegrationTest {

    private fun resolveAssetsDir(): File {
        val candidates = listOf(
            File("src/main/assets"),
            File("app/src/main/assets"),
        )
        return candidates.firstOrNull { it.isDirectory }
            ?: error("Could not locate assets directory from ${File("").absolutePath}")
    }

    @Test
    fun all80DioramaThemesHaveUniqueAnimatedGlbsAnd2DPreviews() {
        val themes = DioramaTheme.entries
        assertEquals(98, themes.size)

        val glbNames = themes.map { BundledGlbCatalog.dioramaGlbName(it) }
        assertEquals(98, glbNames.distinct().size)

        val assetsDir = resolveAssetsDir()
        val modelsDir = File(assetsDir, "models")
        assertTrue("models dir missing: ${modelsDir.absolutePath}", modelsDir.isDirectory)

        themes.forEach { theme ->
            val glbFile = File(modelsDir, BundledGlbCatalog.dioramaGlbName(theme))
            assertTrue("Missing GLB for $theme: ${glbFile.name}", glbFile.isFile)
            assertTrue("GLB too small for $theme: ${glbFile.length()}", glbFile.length() > 10_000L)

            val bytes = glbFile.readBytes()
            val header = ByteBuffer.wrap(bytes, 0, 20).order(ByteOrder.LITTLE_ENDIAN)
            val magic = String(bytes, 0, 4, Charsets.US_ASCII)
            val version = header.getInt(4)
            val chunkLen = header.getInt(12)
            val chunkType = String(bytes, 16, 4, Charsets.US_ASCII)
            assertEquals("Invalid magic in ${glbFile.name}", "glTF", magic)
            assertEquals("Invalid glTF version in ${glbFile.name}", 2, version)
            assertEquals("First chunk not JSON in ${glbFile.name}", "JSON", chunkType)

            val jsonChunk = String(bytes, 20, chunkLen, Charsets.UTF_8)
            assertTrue(
                "No animations embedded in ${glbFile.name}",
                jsonChunk.contains("\"animations\":[{"),
            )

            val previewFile = File(assetsDir, BundledGlbCatalog.dioramaPreviewAssetPath(theme))
            assertTrue("Missing 2D preview PNG for $theme: ${previewFile.path}", previewFile.isFile)
            assertTrue("Preview PNG too small for $theme: ${previewFile.length()}", previewFile.length() > 1_000L)
            val pngHeader = previewFile.inputStream().use { s ->
                ByteArray(8).also { s.read(it) }
            }
            assertEquals(0x89.toByte(), pngHeader[0])
            assertEquals('P'.code.toByte(), pngHeader[1])
            assertEquals('N'.code.toByte(), pngHeader[2])
            assertEquals('G'.code.toByte(), pngHeader[3])
        }
    }

    @Test
    fun dockedAmiiboSelectionSupportsDefaultNullAndExplicitDioramaTheme() {
        val legacy = DockedAmiiboSelection(AmiiboCategoryKind.FAVORITES, "fav", "我的收藏")
        assertNull(legacy.dioramaTheme)

        val themed = DockedAmiiboSelection(
            kind = AmiiboCategoryKind.SERIES,
            id = "kunio",
            label = "热血系列",
            dioramaTheme = DioramaTheme.KUNIO,
        )
        assertEquals(DioramaTheme.KUNIO, themed.dioramaTheme)
        assertEquals("diorama_kunio.glb", BundledGlbCatalog.dioramaGlbName(themed.dioramaTheme!!))
    }
}
