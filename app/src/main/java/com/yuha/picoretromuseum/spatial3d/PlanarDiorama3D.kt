package com.yuha.picoretromuseum.spatial3d

import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.pico.spatial.core.ecs.DirectionalLightComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.ViewCoordinateSpace
import com.pico.spatial.core.ecs.animation.AnimationPlaybackController
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.core.platform.SpatialBuild
import com.pico.spatial.ui.foundation.content.SpatialView
import com.yuha.picoretromuseum.model.DioramaTheme
import com.yuha.picoretromuseum.ui.MiniatureDioramaArtwork
import java.util.Collections
import kotlin.math.abs
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

private const val PLANAR_DIORAMA_TAG = "PlanarDiorama3D"

data class PlanarDioramaSlotItem(
    val key: String,
    val theme: DioramaTheme,
)

private class MountedDioramaEntry(
    val key: String,
    val rootEntity: Entity,
    val pivotEntity: Entity,
    val modelEntity: Entity,
    val spec: PlanarDioramaDisplaySpec,
    var animController: AnimationPlaybackController? = null,
)

/**
 * Renders up to 8 animated 3D Amiibo / Publisher `.glb` models inside a single persistent
 * Form.Planar SpatialView, projecting each model directly onto its measured 2D card slot.
 */
@Composable
fun PlanarDioramaGrid3D(
    items: List<PlanarDioramaSlotItem>,
    slotRects: Map<String, PlanarSlotRect>,
    gridWidthPx: Float,
    gridHeightPx: Float,
    activeKey: String?,
    animPhase: Float,
    isHidden: Boolean,
    onLoadedKeysChanged: (Set<String>) -> Unit,
    onEntityHoverKeyChanged: (String?) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    if (!SpatialBuild.isSpatialPlatform()) {
        LaunchedEffect(Unit) { onLoadedKeysChanged(emptySet()) }
        return
    }

    var sceneRoot by remember { mutableStateOf<Entity?>(null) }
    val mountedEntries = remember { mutableStateMapOf<String, MountedDioramaEntry>() }
    var mountedVersion by remember { mutableIntStateOf(0) }

    val pageSignature = remember(items) {
        items.joinToString("|") { "${it.key}:${it.theme.name}" }
    }

    fun clearMountedEntries() {
        mountedEntries.values.forEach { entry ->
            runCatching { entry.animController?.stop() }
            runCatching { entry.animController?.close() }
            runCatching { entry.modelEntity.stopAllAnimations() }
            runCatching { entry.rootEntity.destroy(true) }
        }
        mountedEntries.clear()
    }

    DisposableEffect(Unit) {
        onDispose {
            clearMountedEntries()
            runCatching { sceneRoot?.destroy(true) }
            sceneRoot = null
            onLoadedKeysChanged(emptySet())
        }
    }

    LaunchedEffect(sceneRoot, pageSignature) {
        val root = sceneRoot ?: return@LaunchedEffect
        onLoadedKeysChanged(emptySet())
        clearMountedEntries()

        if (items.isEmpty()) {
            mountedVersion++
            return@LaunchedEffect
        }

        val pendingCleanup = Collections.synchronizedList(mutableListOf<Entity>())
        try {
            val loadedPairs = withContext(Dispatchers.IO) {
                coroutineScope {
                    items.map { item ->
                        async {
                            val glbName = BundledGlbCatalog.dioramaGlbName(item.theme)
                            val ent = runCatching {
                                Entity.load("asset://models/$glbName")
                            }.onFailure { err ->
                                Log.e(PLANAR_DIORAMA_TAG, "Failed to load diorama $glbName", err)
                            }.getOrNull()
                            if (ent != null) {
                                pendingCleanup.add(ent)
                            }
                            item to ent
                        }
                    }.awaitAll()
                }
            }

            loadedPairs.forEach { (item, loaded) ->
                if (loaded != null) {
                    pendingCleanup.remove(loaded)
                    val spec = PlanarDioramaDisplaySpec.forTheme(item.theme)
                    // Wrap loaded GLB in an offset holder instead of overwriting loaded's TransformComponent,
                    // preserving each GLB root node's baked orientation (e.g. Space1UP_NormRoot yaw) identically to 3D mode.
                    val offsetHolder = Entity().apply {
                        setName("planar_diorama_offset_${item.key}")
                        components.set(
                            TransformComponent(
                                Vector3(0f, -spec.centerY, 0f),
                                EulerAngles(0f, 0f, 0f),
                                Vector3(1f, 1f, 1f),
                            ),
                        )
                        addChild(loaded)
                    }
                    val pivot = Entity().apply {
                        setName("planar_diorama_pivot_${item.key}")
                        components.set(
                            TransformComponent(
                                Vector3.ZERO,
                                EulerAngles(spec.basePitchDeg, spec.baseYawDeg, 0f),
                                Vector3(1f, 1f, 1f),
                            ),
                        )
                        addChild(offsetHolder)
                    }
                    // Pure visual 3D diorama: no CollisionComponent / InteractableComponent so PICO
                    // eye-gaze & pinch raycasts pass directly to the 2D AmiiboGridCard with spatialHoverEffect.
                    val slotRoot = Entity().apply {
                        setName("planar_diorama_slot_${item.key}")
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
                    // Play looping animation on ALL visible 2D Amiibos (not just the focused one)
                    val animCtrl = startLoopingGlbAnimation(loaded)
                    mountedEntries[item.key] = MountedDioramaEntry(
                        key = item.key,
                        rootEntity = slotRoot,
                        pivotEntity = pivot,
                        modelEntity = loaded,
                        spec = spec,
                        animController = animCtrl,
                    )
                }
            }
            mountedVersion++
            onLoadedKeysChanged(mountedEntries.keys.toSet())
            Log.i(PLANAR_DIORAMA_TAG, "Mounted ${mountedEntries.size}/${items.size} 3D dioramas in Planar grid")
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

    LaunchedEffect(mountedVersion, activeKey) {
        mountedEntries.values.forEach { entry ->
            val ctrl = entry.animController
            if (ctrl != null && ctrl.isPaused()) {
                runCatching { ctrl.resume() }
            } else if (ctrl == null || ctrl.isStopped()) {
                entry.animController = startLoopingGlbAnimation(entry.modelEntity)
            }
        }
    }

    SpatialView(
        modifier = modifier.fillMaxSize(),
        initial = { content, _ ->
            val root = Entity().apply {
                setName("planar_diorama_grid_root")
                components.set(TransformComponent())
            }
            content.addEntity(
                Entity().apply {
                    setName("planar_diorama_key_light")
                    components.set(TransformComponent(Vector3(0f, 0.8f, 1.0f), EulerAngles(-24f, -18f, 0f), Vector3(1f, 1f, 1f)))
                    components.set(DirectionalLightComponent(Color4(1.0f, 0.99f, 0.96f, 1f), 4.8f, false))
                },
            )
            content.addEntity(
                Entity().apply {
                    setName("planar_diorama_fill_light")
                    components.set(TransformComponent(Vector3(-0.8f, 0.4f, 0.8f), EulerAngles(-14f, 36f, 0f), Vector3(1f, 1f, 1f)))
                    components.set(DirectionalLightComponent(Color4(0.94f, 0.96f, 1.0f, 1f), 3.4f, false))
                },
            )
            content.addEntity(
                Entity().apply {
                    setName("planar_diorama_bounce_light")
                    components.set(TransformComponent(Vector3(0f, -0.7f, 0.9f), EulerAngles(28f, 0f, 0f), Vector3(1f, 1f, 1f)))
                    components.set(DirectionalLightComponent(Color4(0.96f, 0.97f, 1.0f, 1f), 2.4f, false))
                },
            )
            content.addEntity(
                Entity().apply {
                    setName("planar_diorama_rim_light")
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

            mountedEntries.values.forEach { entry ->
                val rect = slotRects[entry.key]
                val isFocus = entry.key == activeKey
                val tf = if (rect == null) {
                    PlanarSlotTransform3D(0f, 0f, backZ, 0f, visible = false)
                } else {
                    PlanarGrid3DMath.computeSlotPlacement(
                        slot = rect,
                        gridWidthPx = gridWidthPx,
                        gridHeightPx = gridHeightPx,
                        viewHalfWidthM = halfW,
                        viewHalfHeightM = halfH,
                        backZ = backZ,
                        modelHalfExtentX = entry.spec.halfExtentX,
                        modelHalfExtentY = entry.spec.halfExtentY,
                        isEmphasized = isFocus,
                        isHidden = isHidden,
                        fillRatio = 0.80f,
                    )
                }

                entry.rootEntity.components[TransformComponent::class.java]?.apply {
                    if (!tf.visible) {
                        setPosition(Vector3(0f, 0f, backZ - 0.10f))
                        setScaleVector(Vector3(0f, 0f, 0f))
                    } else {
                        // Shift forward +7.5cm toward viewer so no Amiibo rear geometry clips into the 2D glass panel!
                        setPosition(Vector3(tf.x, tf.y, tf.z + 0.075f))
                        setScaleVector(Vector3(tf.scale, tf.scale, tf.scale))
                    }
                }

                entry.pivotEntity.components[TransformComponent::class.java]?.apply {
                    setPosition(Vector3.ZERO)
                    setEulerAngles(EulerAngles(entry.spec.basePitchDeg, entry.spec.baseYawDeg, 0f))
                }
            }
        },
    )
}

/**
 * Animated 3D hero diorama preview mounted inside the RightInfoPanel Amiibo detail slot.
 * Keeps MiniatureDioramaArtwork visible until async .glb loading finishes (or on non-spatial hosts).
 */
@Composable
fun PlanarDioramaHero3D(
    theme: DioramaTheme,
    animPhase: Float,
    modifier: Modifier = Modifier,
) {
    if (!SpatialBuild.isSpatialPlatform()) {
        MiniatureDioramaArtwork(theme = theme, animPhase = animPhase, modifier = modifier)
        return
    }

    var sceneRoot by remember { mutableStateOf<Entity?>(null) }
    var heroRoot by remember { mutableStateOf<Entity?>(null) }
    var heroPivot by remember { mutableStateOf<Entity?>(null) }
    var heroModel by remember { mutableStateOf<Entity?>(null) }
    var heroAnimCtrl by remember { mutableStateOf<AnimationPlaybackController?>(null) }
    var loadedTheme by remember { mutableStateOf<DioramaTheme?>(null) }

    fun disposeCurrentHero() {
        runCatching { heroAnimCtrl?.stop() }
        runCatching { heroAnimCtrl?.close() }
        runCatching { heroModel?.stopAllAnimations() }
        runCatching { heroRoot?.destroy(true) }
        heroAnimCtrl = null
        heroModel = null
        heroPivot = null
        heroRoot = null
        loadedTheme = null
    }

    DisposableEffect(Unit) {
        onDispose {
            disposeCurrentHero()
            runCatching { sceneRoot?.destroy(true) }
            sceneRoot = null
        }
    }

    LaunchedEffect(sceneRoot, theme) {
        val root = sceneRoot ?: return@LaunchedEffect
        disposeCurrentHero()

        val glbName = BundledGlbCatalog.dioramaGlbName(theme)
        var pendingOrphan: Entity? = null
        try {
            val loaded = withContext(Dispatchers.IO) {
                runCatching {
                    Entity.load("asset://models/$glbName")
                }.onFailure { err ->
                    Log.e(PLANAR_DIORAMA_TAG, "Failed to load hero diorama $glbName", err)
                }.getOrNull()
            } ?: return@LaunchedEffect
            pendingOrphan = loaded

            val spec = PlanarDioramaDisplaySpec.forTheme(theme)
            val offsetHolder = Entity().apply {
                setName("planar_hero_diorama_offset_${theme.name.lowercase()}")
                components.set(
                    TransformComponent(
                        Vector3(0f, -spec.centerY, 0f),
                        EulerAngles(0f, 0f, 0f),
                        Vector3(1f, 1f, 1f),
                    ),
                )
                addChild(loaded)
            }
            val pivot = Entity().apply {
                setName("planar_hero_diorama_pivot_${theme.name.lowercase()}")
                components.set(
                    TransformComponent(
                        Vector3.ZERO,
                        EulerAngles(spec.basePitchDeg, spec.baseYawDeg, 0f),
                        Vector3(1f, 1f, 1f),
                    ),
                )
                addChild(offsetHolder)
            }
            val wrapper = Entity().apply {
                setName("planar_hero_diorama_root_${theme.name.lowercase()}")
                components.set(
                    TransformComponent(
                        Vector3.ZERO,
                        EulerAngles(0f, 0f, 0f),
                        Vector3(0f, 0f, 0f),
                    ),
                )
                addChild(pivot)
            }
            root.addChild(wrapper)
            pendingOrphan = null

            heroRoot = wrapper
            heroPivot = pivot
            heroModel = loaded
            heroAnimCtrl = startLoopingGlbAnimation(loaded)
            loadedTheme = theme
            Log.i(PLANAR_DIORAMA_TAG, "Mounted hero 3D diorama $glbName in RightInfoPanel")
        } finally {
            if (pendingOrphan != null) {
                withContext(NonCancellable + Dispatchers.Main) {
                    runCatching { pendingOrphan.destroy(true) }
                }
            }
        }
    }

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        SpatialView(
            modifier = Modifier.fillMaxSize(),
            initial = { content, _ ->
                val root = Entity().apply {
                    setName("planar_diorama_hero_scene_root")
                    components.set(TransformComponent())
                }
                content.addEntity(
                    Entity().apply {
                        setName("planar_hero_key_light")
                        components.set(TransformComponent(Vector3(0f, 0.8f, 1.0f), EulerAngles(-24f, -18f, 0f), Vector3(1f, 1f, 1f)))
                        components.set(DirectionalLightComponent(Color4(1.0f, 0.99f, 0.96f, 1f), 4.8f, false))
                    },
                )
                content.addEntity(
                    Entity().apply {
                        setName("planar_hero_fill_light")
                        components.set(TransformComponent(Vector3(-0.8f, 0.4f, 0.8f), EulerAngles(-14f, 36f, 0f), Vector3(1f, 1f, 1f)))
                        components.set(DirectionalLightComponent(Color4(0.94f, 0.96f, 1.0f, 1f), 3.4f, false))
                    },
                )
                content.addEntity(
                    Entity().apply {
                        setName("planar_hero_bounce_light")
                        components.set(TransformComponent(Vector3(0f, -0.7f, 0.9f), EulerAngles(28f, 0f, 0f), Vector3(1f, 1f, 1f)))
                        components.set(DirectionalLightComponent(Color4(0.96f, 0.97f, 1.0f, 1f), 2.4f, false))
                    },
                )
                content.addEntity(
                    Entity().apply {
                        setName("planar_hero_rim_light")
                        components.set(TransformComponent(Vector3(0f, 0.6f, -0.9f), EulerAngles(-24f, 180f, 0f), Vector3(1f, 1f, 1f)))
                        components.set(DirectionalLightComponent(Color4(0.98f, 0.96f, 0.93f, 1f), 2.2f, false))
                    },
                )
                content.addEntity(root)
                sceneRoot = root
            },
            update = { content, _ ->
                val wrapper = heroRoot ?: return@SpatialView
                val pivot = heroPivot ?: return@SpatialView
                val activeTheme = loadedTheme ?: return@SpatialView
                val backCorner = runCatching {
                    content.convertPosition(
                        Vector3.ZERO,
                        ViewCoordinateSpace.Local,
                        content.localSpatialCoordinateSpace,
                    )
                }.getOrNull() ?: return@SpatialView

                val halfW = abs(backCorner.x)
                val halfH = abs(backCorner.y)
                if (halfW <= 0.005f || halfH <= 0.005f) return@SpatialView

                val spec = PlanarDioramaDisplaySpec.forTheme(activeTheme)
                val fitScale = min(
                    (halfW * 0.78f) / spec.halfExtentX,
                    (halfH * 0.78f) / spec.halfExtentY,
                )
                val forwardZ = (min(halfW, halfH) * 0.38f).coerceIn(0.014f, 0.036f)
                wrapper.components[TransformComponent::class.java]?.apply {
                    setPosition(Vector3(0f, 0f, backCorner.z + forwardZ))
                    setScaleVector(Vector3(fitScale, fitScale, fitScale))
                }

                pivot.components[TransformComponent::class.java]?.apply {
                    setPosition(Vector3.ZERO)
                    setEulerAngles(EulerAngles(spec.basePitchDeg, spec.baseYawDeg, 0f))
                }
            },
        )
    }
}
