package com.yuha.picoretromuseum.spatial3d

import android.content.Context
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.animation.AnimationPlayConfig
import com.pico.spatial.core.ecs.animation.AnimationPlaybackController
import com.pico.spatial.core.ecs.animation.AnimationTransitionMode
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.core.platform.SpatialBuild
import com.pico.spatial.ui.foundation.content.SpatialView
import com.yuha.picoretromuseum.model.DioramaTheme
import com.yuha.picoretromuseum.ui.MiniatureDioramaArtwork
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Cached lookup of bundled .glb files under app/src/main/assets/models/.
 */
object BundledGlbCatalog {
    @Volatile
    private var cachedModels: Set<String>? = null

    fun modelNames(context: Context): Set<String> {
        cachedModels?.let { return it }
        val names = runCatching {
            context.assets.list("models")?.toSet().orEmpty()
        }.getOrDefault(emptySet())
        cachedModels = names
        return names
    }

    fun dioramaGlbName(theme: DioramaTheme): String =
        if (theme.name.startsWith("PUB_")) {
            "logo_${theme.name.removePrefix("PUB_").lowercase()}.glb"
        } else {
            "diorama_${theme.name.lowercase()}.glb"
        }

    fun dioramaPreviewAssetPath(theme: DioramaTheme): String =
        "diorama_previews/${dioramaGlbName(theme).removeSuffix(".glb")}.png"

    fun logoGlbName(id: String): String =
        "logo_${id.lowercase()}.glb"

    fun hasDioramaGlb(context: Context, theme: DioramaTheme): Boolean =
        dioramaGlbName(theme) in modelNames(context)

    fun hasLogoGlb(context: Context, id: String): Boolean =
        logoGlbName(id) in modelNames(context)
}

/**
 * Starts the first embedded glTF animation clip on [entity] in an infinite loop.
 */
fun startLoopingGlbAnimation(entity: Entity): AnimationPlaybackController? =
    runCatching {
        val animRes = entity.getAnimationResources().firstOrNull() ?: return null
        entity.playAnimation(
            animRes.repeat(-1),
            AnimationPlayConfig(0f, AnimationTransitionMode.DEFAULT, 0, 1f),
        )
    }.getOrNull()

/**
 * Full 3D Pixel Diorama Preview Container:
 * - Loads Blender-exported step-animated .glb from asset://models/diorama_{theme}.glb
 * - Plays glTF step animation on focus (isFocused = true) and pauses on idle for low power
 * - Falls back to MiniatureDioramaArtwork when running on non-spatial host or when .glb is absent
 */
@Composable
fun Diorama3DContainer(
    theme: DioramaTheme,
    isFocused: Boolean,
    animPhase: Float,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val hasGlb = remember(theme) { BundledGlbCatalog.hasDioramaGlb(context, theme) }

    if (!SpatialBuild.isSpatialPlatform() || !hasGlb) {
        MiniatureDioramaArtwork(theme = theme, animPhase = animPhase, modifier = modifier)
        return
    }

    var dioramaEntity by remember(theme) { mutableStateOf<Entity?>(null) }
    var animController by remember(theme) { mutableStateOf<AnimationPlaybackController?>(null) }

    DisposableEffect(theme) {
        onDispose {
            runCatching { animController?.stop() }
            runCatching { animController?.close() }
            runCatching { dioramaEntity?.stopAllAnimations() }
            runCatching { dioramaEntity?.destroy() }
            animController = null
            dioramaEntity = null
        }
    }

    // Pause/resume animation based on focus state for low-power idle
    LaunchedEffect(dioramaEntity, isFocused) {
        val entity = dioramaEntity ?: return@LaunchedEffect
        val ctrl = animController
        if (isFocused) {
            if (ctrl != null && ctrl.isPaused()) {
                runCatching { ctrl.resume() }
            } else if (ctrl == null || ctrl.isStopped()) {
                animController = startLoopingGlbAnimation(entity)
            }
        } else {
            if (ctrl != null && ctrl.isPlaying()) {
                runCatching { ctrl.pause() }
            }
        }
    }

    SpatialView(
        modifier = modifier.fillMaxSize(),
        initial = { content, _ ->
            withContext(Dispatchers.IO) {
                runCatching {
                    val glbUri = "asset://models/${BundledGlbCatalog.dioramaGlbName(theme)}"
                    val entity = Entity.load(glbUri)
                    entity.components[TransformComponent::class.java]?.apply {
                        setPosition(Vector3(0f, -0.06f, 0f))
                        scaleBy(1.15f)
                    }
                    content.addEntity(entity)
                    dioramaEntity = entity

                    if (isFocused) {
                        animController = startLoopingGlbAnimation(entity)
                    }
                }
            }
        },
        update = { _, _ ->
            dioramaEntity?.components?.get(TransformComponent::class.java)?.apply {
                val swayYaw = if (isFocused) sin(animPhase * 2f * Math.PI).toFloat() * 14f else 0f
                setEulerAngles(EulerAngles(0f, swayYaw, 0f))
            }
        },
    )
}
