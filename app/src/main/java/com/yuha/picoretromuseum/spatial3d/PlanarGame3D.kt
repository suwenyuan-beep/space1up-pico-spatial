package com.yuha.picoretromuseum.spatial3d

import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.Log
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.pico.spatial.core.ecs.DirectionalLightComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.ViewCoordinateSpace
import com.yuha.picoretromuseum.model.PlatformType
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MaterialCullingMode
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.core.platform.SpatialBuild
import com.pico.spatial.ui.foundation.content.SpatialView
import com.yuha.picoretromuseum.model.RetroGame
import java.io.File
import java.util.Collections
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

private const val PLANAR_GAME_TAG = "PlanarGame3D"

private class MountedGameEntry(
    val gameId: String,
    val rootEntity: Entity,
    val pivotEntity: Entity,
    val boxRootEntity: Entity?,
    val comboHalfW: Float,
    val comboHalfH: Float,
    val cartRestOffset: Vector3,
    val spec: PlanarGameMediaSpec,
    val managedMeshes: List<MeshResource>,
    val managedTextures: List<TextureResource>,
)

private data class PreparedGameAssets(
    val game: RetroGame,
    val spec: PlanarGameMediaSpec,
    val shellEntity: Entity?,
    val ps1CaseEntity: Entity?,
    val labelBitmap: Bitmap,
    val coverBitmap: Bitmap?,
)

/**
 * Renders up to 8 platform-accurate 3D cartridges / PS1 optical discs / arcade JAMMA PCBs
 * inside a single persistent Form.Planar SpatialView, with custom cover label textures and
 * smooth physical cartridge-drop animation into the bottom launch slot.
 */
@Composable
fun PlanarGameGrid3D(
    games: List<RetroGame>,
    slotRects: Map<String, PlanarSlotRect>,
    dropSlotRect: PlanarSlotRect?,
    gridWidthPx: Float,
    gridHeightPx: Float,
    selectedGameId: String?,
    hoveredGameId: String?,
    droppingGameId: String?,
    dropProgress: Float,
    mediaPackDir: String,
    animPhase: Float,
    onLoadedGameIdsChanged: (Set<String>) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!SpatialBuild.isSpatialPlatform()) {
        LaunchedEffect(Unit) { onLoadedGameIdsChanged(emptySet()) }
        return
    }

    val appAssets = LocalContext.current.assets
    var sceneRoot by remember { mutableStateOf<Entity?>(null) }
    val mountedEntries = remember { mutableStateMapOf<String, MountedGameEntry>() }

    val pageSignature = remember(games, mediaPackDir) {
        games.joinToString("|") { "${it.id}:${it.platform.name}" } + "#$mediaPackDir"
    }

    fun clearMountedEntries() {
        mountedEntries.values.forEach { entry ->
            runCatching { entry.rootEntity.destroy(true) }
            runCatching { entry.boxRootEntity?.destroy(true) }
            entry.managedMeshes.forEach { runCatching { it.close() } }
            entry.managedTextures.forEach { runCatching { it.close() } }
        }
        mountedEntries.clear()
    }

    DisposableEffect(Unit) {
        onDispose {
            clearMountedEntries()
            runCatching { sceneRoot?.destroy(true) }
            sceneRoot = null
            onLoadedGameIdsChanged(emptySet())
        }
    }

    LaunchedEffect(sceneRoot, pageSignature) {
        val root = sceneRoot ?: return@LaunchedEffect
        onLoadedGameIdsChanged(emptySet())
        clearMountedEntries()

        if (games.isEmpty()) return@LaunchedEffect

        val pendingCleanup = Collections.synchronizedList(mutableListOf<Entity>())
        try {
            val preparedList = withContext(Dispatchers.IO) {
                coroutineScope {
                    games.map { game ->
                        async {
                            val useUsNes = game.platform == PlatformType.FC &&
                                PlanarGameMediaSpec.isPortraitFcLabelAsset(appAssets, game.id)
                            val spec = PlanarGameMediaSpec.forPlatform(game.platform, useUsNesCart = useUsNes)
                            val shell = runCatching {
                                Entity.load("asset://models/${spec.glbAsset}")
                            }.onFailure { err ->
                                Log.e(PLANAR_GAME_TAG, "Failed to load ${spec.glbAsset}", err)
                            }.getOrNull()
                            if (shell != null) {
                                pendingCleanup.add(shell)
                            }
                            val ps1Case = if (game.platform == PlatformType.PS1) {
                                runCatching { Entity.load("asset://models/case_ps1_jewel.glb") }.getOrNull()?.also {
                                    pendingCleanup.add(it)
                                }
                            } else {
                                null
                            }
                            val coverBmp = if (game.platform != PlatformType.ARCADE) {
                                loadBundledBoxFrontBitmap(appAssets, game)
                            } else {
                                null
                            }
                            val labelBmp = createRichGameLabelBitmap(
                                game = game,
                                isCircularDisc = spec.isCircularDisc,
                                labelAspect = spec.labelW / spec.labelH.coerceAtLeast(0.001f),
                                mediaPackDir = mediaPackDir,
                                assets = appAssets,
                            )
                            PreparedGameAssets(game, spec, shell, ps1Case, labelBmp, coverBmp)
                        }
                    }.awaitAll()
                }
            }

            preparedList.forEach { prep ->
                val game = prep.game
                val spec = prep.spec
                val meshes = mutableListOf<MeshResource>()
                val textures = mutableListOf<TextureResource>()

                val shell = prep.shellEntity?.also {
                    pendingCleanup.remove(it)
                } ?: ProceduralMeshFactory.boxEntity(
                    name = "planar_game_fallback_${game.id}",
                    width = spec.halfExtentX * 2f,
                    height = spec.halfExtentY * 2f,
                    depth = 0.016f,
                    colorHex = game.cartColorHex,
                ).let { (ent, meshRes) ->
                    meshes.add(meshRes)
                    ent
                }

                val labelTex = TextureResource.create(prep.labelBitmap)
                textures.add(labelTex)
                runCatching { if (!prep.labelBitmap.isRecycled) prep.labelBitmap.recycle() }

                val (labelEnt, labelMeshRes) = buildLabelQuad(
                    name = "planar_game_label_${game.id}",
                    width = spec.labelW,
                    height = spec.labelH,
                    texture = labelTex,
                    transparent = spec.isCircularDisc,
                    curveDropMeters = spec.labelCurveDrop,
                )
                meshes.add(labelMeshRes)
                labelEnt.components.set(
                    TransformComponent(
                        Vector3(spec.labelX, spec.labelY, spec.labelZ),
                        EulerAngles(0f, 0f, 0f),
                        Vector3(1f, 1f, 1f),
                    ),
                )

                // Build 3D Retail Box / PS1 Jewel Case (separate root so it stays in the slot when cartridge drops!)
                val showRetailBox = game.platform != PlatformType.ARCADE
                var boxRoot: Entity? = null
                var comboHalfW = spec.halfExtentX
                var comboHalfH = spec.halfExtentY
                var cartRestOffset = Vector3.ZERO

                if (showRetailBox) {
                    val frontTex = if (prep.coverBitmap != null) {
                        TextureResource.create(prep.coverBitmap).also {
                            textures.add(it)
                            runCatching { if (!prep.coverBitmap.isRecycled) prep.coverBitmap.recycle() }
                        }
                    } else {
                        labelTex
                    }
                    val (bw, bh, bd) = if (game.platform == PlatformType.PS1) {
                        // Exact same physical dimensions as 3D ImmersiveZeroGPoolEngine case_ps1_jewel.glb
                        Triple(0.126f, 0.116f, 0.0124f)
                    } else {
                        val aspect = if (prep.coverBitmap != null && prep.coverBitmap.height > 0) {
                            prep.coverBitmap.width.toFloat() / prep.coverBitmap.height.toFloat()
                        } else {
                            1.35f
                        }
                        when {
                            aspect > 1.28f -> Triple(0.136f, (0.136f / aspect).coerceIn(0.082f, 0.112f), 0.022f)
                            aspect < 0.92f -> Triple((0.126f * aspect).coerceIn(0.088f, 0.116f), 0.126f, 0.022f)
                            else -> Triple(0.114f, (0.114f / aspect).coerceIn(0.102f, 0.120f), 0.022f)
                        }
                    }

                    // Compute exact combined Box + Cartridge bounding box and subtract its centroid
                    // so EVERY platform (even tiny GBC/GBA carts next to wide boxes) sits dead-center in its grid cell!
                    val rawBoxX = -0.022f
                    val rawBoxY = 0.008f
                    val rawCartX = 0.022f
                    val rawCartY = -0.010f
                    val minX = kotlin.math.min(rawBoxX - bw * 0.5f, rawCartX - spec.halfExtentX)
                    val maxX = max(rawBoxX + bw * 0.5f, rawCartX + spec.halfExtentX)
                    val minY = kotlin.math.min(rawBoxY - bh * 0.5f, rawCartY - spec.halfExtentY)
                    val maxY = max(rawBoxY + bh * 0.5f, rawCartY + spec.halfExtentY)
                    val centerX = (minX + maxX) * 0.5f
                    val centerY = (minY + maxY) * 0.5f
                    comboHalfW = (maxX - minX) * 0.5f
                    comboHalfH = (maxY - minY) * 0.5f
                    cartRestOffset = Vector3(rawCartX - centerX, rawCartY - centerY, 0.018f)

                    val boxGroup = Entity().apply {
                        setName("planar_game_box_pivot_${game.id}")
                        components.set(
                            TransformComponent(
                                Vector3(rawBoxX - centerX, rawBoxY - centerY, -0.018f),
                                EulerAngles(4f, 10f, 0f),
                                Vector3(1f, 1f, 1f),
                            ),
                        )
                    }

                    if (game.platform == PlatformType.PS1) {
                        val caseShell = prep.ps1CaseEntity?.also {
                            pendingCleanup.remove(it)
                        } ?: ProceduralMeshFactory.boxEntity(
                            name = "planar_ps1_case_body_${game.id}",
                            width = bw,
                            height = bh,
                            depth = bd,
                            colorHex = 0xFF141820,
                        ).let { (e, res) -> meshes.add(res); e }
                        boxGroup.addChild(caseShell)
                        // Exact clear-plastic window of case_ps1_jewel.glb: fills plastic face edge-to-edge without covering left black hinge strip!
                        val frontQuad = ProceduralMeshFactory.screenQuadEntity(
                            name = "planar_ps1_case_front_${game.id}",
                            width = 0.1174f,
                            height = 0.1136f,
                            initialTexture = frontTex,
                        ).let { (e, res, _) -> meshes.add(res); e }.apply {
                            components.set(
                                TransformComponent(
                                    Vector3(0.0029f, 0f, bd * 0.5f + 0.0007f),
                                    EulerAngles(),
                                    Vector3(1f, 1f, 1f),
                                ),
                            )
                        }
                        boxGroup.addChild(frontQuad)
                    } else {
                        val boxBody = ProceduralMeshFactory.boxEntity(
                            name = "planar_box_body_${game.id}",
                            width = bw,
                            height = bh,
                            depth = bd,
                            colorHex = game.boxColorHex,
                        ).let { (e, res) -> meshes.add(res); e }
                        boxGroup.addChild(boxBody)
                        val frontQuad = ProceduralMeshFactory.screenQuadEntity(
                            name = "planar_box_front_${game.id}",
                            width = bw * 0.992f,
                            height = bh * 0.992f,
                            initialTexture = frontTex,
                        ).let { (e, res, _) -> meshes.add(res); e }.apply {
                            components.set(
                                TransformComponent(
                                    Vector3(0f, 0f, bd * 0.5f + 0.0008f),
                                    EulerAngles(),
                                    Vector3(1f, 1f, 1f),
                                ),
                            )
                        }
                        boxGroup.addChild(frontQuad)
                    }

                    val bRoot = Entity().apply {
                        setName("planar_game_box_slot_${game.id}")
                        components.set(
                            TransformComponent(
                                Vector3.ZERO,
                                EulerAngles(0f, 0f, 0f),
                                Vector3(0f, 0f, 0f),
                            ),
                        )
                        addChild(boxGroup)
                    }
                    root.addChild(bRoot)
                    boxRoot = bRoot
                }

                val pivot = Entity().apply {
                    setName("planar_game_pivot_${game.id}")
                    components.set(
                        TransformComponent(
                            cartRestOffset,
                            EulerAngles(8f, -12f, 0f),
                            Vector3(1f, 1f, 1f),
                        ),
                    )
                    addChild(shell)
                    addChild(labelEnt)
                }
                val slotRoot = Entity().apply {
                    setName("planar_game_slot_${game.id}")
                    components.set(
                        TransformComponent(
                            Vector3.ZERO,
                            EulerAngles(0f, 0f, 0f),
                            Vector3(0f, 0f, 0f),
                        ),
                    )
                    addChild(pivot)
                }
                root.addChild(slotRoot)
                mountedEntries[game.id] = MountedGameEntry(
                    gameId = game.id,
                    rootEntity = slotRoot,
                    pivotEntity = pivot,
                    boxRootEntity = boxRoot,
                    comboHalfW = comboHalfW,
                    comboHalfH = comboHalfH,
                    cartRestOffset = cartRestOffset,
                    spec = spec,
                    managedMeshes = meshes,
                    managedTextures = textures,
                )
            }

            onLoadedGameIdsChanged(mountedEntries.keys.toSet())
            Log.i(PLANAR_GAME_TAG, "Mounted ${mountedEntries.size}/${games.size} 3D game media models")
        } finally {
            if (pendingCleanup.isNotEmpty()) {
                withContext(NonCancellable + Dispatchers.Main) {
                    pendingCleanup.forEach { orphan ->
                        runCatching { orphan.destroy(true) }
                    }
                    pendingCleanup.clear()
                }
            }
        }
    }

    SpatialView(
        modifier = modifier.fillMaxSize(),
        initial = { content, _ ->
            val root = Entity().apply {
                setName("planar_game_grid_root")
                components.set(TransformComponent())
            }
            // Bright 4-point gallery lightbox rig compensating for zero MR room IBL in Form.Planar
            content.addEntity(
                Entity().apply {
                    setName("planar_game_key_light")
                    components.set(TransformComponent(Vector3(0f, 0.8f, 1.0f), EulerAngles(-24f, -18f, 0f), Vector3(1f, 1f, 1f)))
                    components.set(DirectionalLightComponent(Color4(1.0f, 0.99f, 0.96f, 1f), 4.8f, false))
                },
            )
            content.addEntity(
                Entity().apply {
                    setName("planar_game_fill_light")
                    components.set(TransformComponent(Vector3(-0.8f, 0.4f, 0.8f), EulerAngles(-14f, 36f, 0f), Vector3(1f, 1f, 1f)))
                    components.set(DirectionalLightComponent(Color4(0.94f, 0.96f, 1.0f, 1f), 3.4f, false))
                },
            )
            content.addEntity(
                Entity().apply {
                    setName("planar_game_bounce_light")
                    components.set(TransformComponent(Vector3(0f, -0.7f, 0.9f), EulerAngles(28f, 0f, 0f), Vector3(1f, 1f, 1f)))
                    components.set(DirectionalLightComponent(Color4(0.96f, 0.97f, 1.0f, 1f), 2.4f, false))
                },
            )
            content.addEntity(
                Entity().apply {
                    setName("planar_game_rim_light")
                    components.set(TransformComponent(Vector3(0f, 0.6f, -0.9f), EulerAngles(-24f, 180f, 0f), Vector3(1f, 1f, 1f)))
                    components.set(DirectionalLightComponent(Color4(0.98f, 0.96f, 0.93f, 1f), 2.2f, false))
                },
            )
            content.addEntity(root)
            sceneRoot = root
        },
        update = { content, _ ->
            val backCorner = runCatching {
                content.convertPosition(
                    Vector3.ZERO,
                    ViewCoordinateSpace.Local,
                    content.localSpatialCoordinateSpace,
                )
            }.getOrNull() ?: return@SpatialView

            val halfW = abs(backCorner.x)
            val halfH = abs(backCorner.y)
            val backZ = backCorner.z

            val dropTargetX: Float
            val dropTargetY: Float
            val dropTargetZ: Float
            if (dropSlotRect != null && gridWidthPx > 0.001f && gridHeightPx > 0.001f) {
                val u = (dropSlotRect.leftPx + dropSlotRect.widthPx * 0.5f) / gridWidthPx
                val v = (dropSlotRect.topPx + dropSlotRect.heightPx * 0.5f) / gridHeightPx
                dropTargetX = (u * 2f - 1f) * halfW
                dropTargetY = (1f - v * 2f) * halfH
                dropTargetZ = backZ + 0.016f
            } else {
                dropTargetX = 0f
                dropTargetY = -halfH * 0.88f
                dropTargetZ = backZ + 0.016f
            }

            mountedEntries.values.forEach { entry ->
                val rect = slotRects[entry.gameId]
                val isDropping = entry.gameId == droppingGameId
                val isOtherWhileDropping = droppingGameId != null && !isDropping
                val isEmphasized = entry.gameId == selectedGameId || entry.gameId == hoveredGameId

                val baseTf = if (rect == null) {
                    PlanarSlotTransform3D(0f, 0f, backZ, 0f, visible = false)
                } else {
                    PlanarGrid3DMath.computeSlotPlacement(
                        slot = rect,
                        gridWidthPx = gridWidthPx,
                        gridHeightPx = gridHeightPx,
                        viewHalfWidthM = halfW,
                        viewHalfHeightM = halfH,
                        backZ = backZ,
                        modelHalfExtentX = entry.comboHalfW,
                        modelHalfExtentY = entry.comboHalfH,
                        isEmphasized = isEmphasized,
                        isHidden = false,
                        fillRatio = 0.86f,
                    )
                }

                // Box always stays cleanly seated inside its card slot (never drops into the cartridge slot!)
                entry.boxRootEntity?.components?.get<TransformComponent>()?.apply {
                    if (!baseTf.visible) {
                        setPosition(Vector3(0f, 0f, backZ - 0.10f))
                        setScaleVector(Vector3(0f, 0f, 0f))
                    } else {
                        val boxScale = if (isOtherWhileDropping) baseTf.scale * 0.92f else baseTf.scale
                        setPosition(Vector3(baseTf.x, baseTf.y, baseTf.z))
                        setScaleVector(Vector3(boxScale, boxScale, boxScale))
                    }
                }

                if (isDropping && baseTf.visible) {
                    val dropTf = PlanarGrid3DMath.computeDropAnimation(
                        start = baseTf,
                        targetX = dropTargetX,
                        targetY = dropTargetY,
                        targetZ = dropTargetZ,
                        progress = dropProgress,
                    )
                    entry.rootEntity.components[TransformComponent::class.java]?.apply {
                        setPosition(Vector3(dropTf.x, dropTf.y, dropTf.z))
                        setScaleVector(Vector3(dropTf.scale, dropTf.scale, dropTf.scale))
                    }
                    val p = dropProgress.coerceIn(0f, 1f)
                    val easeOut = 1f - (1f - p) * (1f - p)
                    entry.pivotEntity.components[TransformComponent::class.java]?.apply {
                        setPosition(
                            Vector3(
                                entry.cartRestOffset.x * (1f - easeOut),
                                entry.cartRestOffset.y * (1f - easeOut),
                                entry.cartRestOffset.z * (1f - easeOut),
                            ),
                        )
                        setEulerAngles(EulerAngles(8f * (1f - easeOut), -12f * (1f - easeOut), 0f))
                    }
                } else {
                    val displayScale = if (isOtherWhileDropping) baseTf.scale * 0.92f else baseTf.scale
                    entry.rootEntity.components[TransformComponent::class.java]?.apply {
                        if (!baseTf.visible) {
                            setPosition(Vector3(0f, 0f, backZ - 0.10f))
                            setScaleVector(Vector3(0f, 0f, 0f))
                        } else {
                            setPosition(Vector3(baseTf.x, baseTf.y, baseTf.z))
                            setScaleVector(Vector3(displayScale, displayScale, displayScale))
                        }
                    }

                    entry.pivotEntity.components[TransformComponent::class.java]?.apply {
                        setPosition(entry.cartRestOffset)
                        setEulerAngles(EulerAngles(8f, -12f, 0f))
                    }
                }
            }
        },
    )
}

private fun buildLabelQuad(
    name: String,
    width: Float,
    height: Float,
    texture: TextureResource,
    transparent: Boolean,
    curveDropMeters: Float = 0f,
): Pair<Entity, MeshResource> {
    if (!transparent) {
        val (ent, res, _) = ProceduralMeshFactory.curvedLabelEntity(
            name = name,
            width = width,
            height = height,
            curveDropMeters = curveDropMeters,
            initialTexture = texture,
        )
        return ent to res
    }
    // Circular PS1 Optical Disc uses an OPAQUE annular disc ring mesh (zero transparent corner pixels -> never punches a hole through 2D background!)
    val outerR = (width * 0.5f).coerceAtLeast(0.01f)
    val innerR = outerR * 0.22f
    val (ent, res, _) = ProceduralMeshFactory.discRingQuadEntity(
        name = name,
        innerRadius = innerR,
        outerRadius = outerR,
        initialTexture = texture,
    )
    return ent to res
}

/** Strictly loads the retail box / jewel-case front cover (_front), matching 3D mode's loadCoverBitmap(game, "_front"). */
private fun loadBundledBoxFrontBitmap(assets: AssetManager, game: RetroGame): Bitmap? {
    val candidates = listOf(
        "game_covers/${game.id}_front.webp",
        "game_covers/${game.id}_front.jpg",
        "game_covers/${game.id}_front.png",
    )
    for (path in candidates) {
        val decoded = runCatching {
            assets.open(path).use { stream -> BitmapFactory.decodeStream(stream) }
        }.getOrNull()
        if (decoded != null) return decoded
    }
    return null
}

/** Loads the cartridge sticker / PS1 optical disc face (_label, falling back to _front), matching 3D mode. */
private fun loadBundledCartLabelBitmap(assets: AssetManager, game: RetroGame): Bitmap? {
    val candidates = listOf(
        "game_covers/${game.id}_label.webp",
        "game_covers/${game.id}_front.webp",
        "game_covers/${game.id}_front.jpg",
        "game_covers/${game.id}_front.png",
    )
    for (path in candidates) {
        val decoded = runCatching {
            assets.open(path).use { stream -> BitmapFactory.decodeStream(stream) }
        }.getOrNull()
        if (decoded != null) return decoded
    }
    return null
}

private fun createRichGameLabelBitmap(
    game: RetroGame,
    isCircularDisc: Boolean,
    labelAspect: Float = 1.5f,
    mediaPackDir: String,
    assets: AssetManager? = null,
): Bitmap {
    val bundledCover = assets?.let { loadBundledCartLabelBitmap(it, game) }
    val externalCover = bundledCover ?: findExternalCoverBitmap(game, mediaPackDir)

    // Match 3D mode directly: GBA/GBC/GB use their native crisp cartridge labels directly;
    // other rectangular cartridges use proportional aspect-fit with blurred artwork side-skin!
    if (!isCircularDisc && externalCover != null) {
        return if (game.platform in setOf(
                com.yuha.picoretromuseum.model.PlatformType.GBA,
                com.yuha.picoretromuseum.model.PlatformType.GBC,
                com.yuha.picoretromuseum.model.PlatformType.GB,
                com.yuha.picoretromuseum.model.PlatformType.MD,
                com.yuha.picoretromuseum.model.PlatformType.FC,
            )
        ) {
            externalCover
        } else {
            CartridgeLabelComposer.composeProportionalLabel(
                src = externalCover,
                targetAspect = labelAspect,
                accentColorHex = game.accentColorHex,
            )
        }
    }

    val size = 256
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)

    val boxArgb = (0xFF000000L or (game.boxColorHex and 0xFFFFFFL)).toInt()
    val accentArgb = (0xFF000000L or (game.accentColorHex and 0xFFFFFFL)).toInt()
    val darkArgb = 0xFF0F172A.toInt()

    if (isCircularDisc) {
        canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
        val clipPath = Path().apply { addCircle(128f, 128f, 122f, Path.Direction.CW) }
        canvas.save()
        canvas.clipPath(clipPath)

        val discPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, 256f, 256f,
                intArrayOf(boxArgb, accentArgb, darkArgb),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, 256f, 256f, discPaint)

        if (externalCover != null) {
            val coverPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            canvas.drawBitmap(externalCover, null, Rect(0, 0, 256, 256), coverPaint)
            externalCover.recycle()
        } else {
            drawDeterministicEmblem(canvas, game.id.hashCode(), accentArgb, 128f, 128f, 92f)
        }

        // Subtle metallic track rings
        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            color = 0x55FFFFFF
        }
        canvas.drawCircle(128f, 128f, 118f, ringPaint)
        canvas.drawCircle(128f, 128f, 94f, ringPaint)

        // Header & title band
        val bandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xCC090D16.toInt() }
        canvas.drawRect(0f, 38f, 256f, 70f, bandPaint)
        canvas.drawRect(0f, 178f, 256f, 224f, bandPaint)

        val hdrPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("PLAYSTATION · ${game.releaseYear}", 128f, 60f, hdrPaint)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(game.title.take(12), 128f, 206f, titlePaint)
        canvas.restore()

        // Frosted inner hub ring & transparent center spindle punch-out
        val hubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 14f
            color = 0xCCCBD5E1.toInt()
        }
        canvas.drawCircle(128f, 128f, 37f, hubPaint)

        val clearPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
        }
        canvas.drawCircle(128f, 128f, 30f, clearPaint)
        return bmp
    }

    // Rectangular cartridge / PCB cover label
    val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = LinearGradient(
            0f, 0f, 0f, 256f,
            intArrayOf(boxArgb, darkArgb),
            null,
            Shader.TileMode.CLAMP,
        )
    }
    canvas.drawRoundRect(RectF(0f, 0f, 256f, 256f), 12f, 12f, bgPaint)

    if (externalCover != null) {
        val coverPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(externalCover, null, Rect(8, 42, 248, 208), coverPaint)
        externalCover.recycle()
    } else {
        drawDeterministicEmblem(canvas, game.id.hashCode(), accentArgb, 128f, 120f, 76f)
    }

    // Top platform header bar
    val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accentArgb }
    canvas.drawRect(0f, 0f, 256f, 44f, headerPaint)
    val headerShade = Paint().apply { color = 0x33000000 }
    canvas.drawRect(0f, 38f, 256f, 44f, headerShade)

    val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 20f
        typeface = Typeface.DEFAULT_BOLD
    }
    canvas.drawText(game.platform.shortCode, 14f, 29f, badgePaint)
    badgePaint.textAlign = Paint.Align.RIGHT
    badgePaint.color = 0xFFFDE047.toInt()
    canvas.drawText(game.releaseYear.toString(), 242f, 29f, badgePaint)

    // Bottom title plate for high readability
    val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xDC0B1220.toInt() }
    canvas.drawRect(0f, 142f, 256f, 256f, footerPaint)

    val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 23f
        typeface = Typeface.DEFAULT_BOLD
    }
    val staticLayout = StaticLayout.Builder
        .obtain(game.title, 0, game.title.length, titlePaint, 228)
        .setAlignment(Layout.Alignment.ALIGN_NORMAL)
        .setMaxLines(2)
        .build()
    canvas.save()
    canvas.translate(14f, 152f)
    staticLayout.draw(canvas)
    canvas.restore()

    val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFB0C4DE.toInt()
        textSize = 14f
        typeface = Typeface.DEFAULT
    }
    canvas.drawText(game.englishTitle.take(26), 14f, 238f, subPaint)

    // Outer metallic/colored frame
    val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 6f
        color = accentArgb
    }
    canvas.drawRoundRect(RectF(3f, 3f, 253f, 253f), 10f, 10f, borderPaint)

    return bmp
}

private fun drawDeterministicEmblem(
    canvas: Canvas,
    seed: Int,
    accentArgb: Int,
    cx: Float,
    cy: Float,
    radius: Float,
) {
    val s = abs(seed)
    val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = accentArgb
        alpha = 72
    }
    canvas.drawCircle(cx, cy, radius, glowPaint)

    // Retro scanlines across art area
    val scanPaint = Paint().apply {
        color = 0x26FFFFFF
        strokeWidth = 2f
    }
    var y = cy - radius
    while (y <= cy + radius) {
        canvas.drawLine(cx - radius, y, cx + radius, y, scanPaint)
        y += 8f
    }

    // Geometric crest / starburst
    val rays = 6 + (s % 5)
    val rayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = if (s % 2 == 0) 0xFFFACC15.toInt() else Color.WHITE
        alpha = 180
        strokeWidth = 4f
    }
    for (i in 0 until rays) {
        val ang = (2.0 * PI * i / rays) + (s % 360) * (PI / 180.0)
        val x1 = cx + (cos(ang) * radius * 0.25f).toFloat()
        val y1 = cy + (sin(ang) * radius * 0.25f).toFloat()
        val x2 = cx + (cos(ang) * radius * 0.82f).toFloat()
        val y2 = cy + (sin(ang) * radius * 0.82f).toFloat()
        canvas.drawLine(x1, y1, x2, y2, rayPaint)
    }

    val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = accentArgb
        alpha = 220
    }
    canvas.drawCircle(cx, cy, radius * 0.28f, corePaint)
    val coreRim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f
        color = Color.WHITE
    }
    canvas.drawCircle(cx, cy, radius * 0.28f, coreRim)
}

private fun findExternalCoverBitmap(game: RetroGame, mediaPackDir: String): Bitmap? {
    if (mediaPackDir.isBlank()) return null
    val plat = game.platform.name.lowercase()
    val candidates = listOf(
        File(mediaPackDir, "covers/${game.id}.png"),
        File(mediaPackDir, "covers/${game.id}.jpg"),
        File(mediaPackDir, "covers/$plat/${game.id}.png"),
        File(mediaPackDir, "covers/$plat/${game.id}.jpg"),
    )
    for (file in candidates) {
        if (file.isFile && file.length() > 128L) {
            val decoded = runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
            if (decoded != null) return decoded
        }
    }
    return null
}
