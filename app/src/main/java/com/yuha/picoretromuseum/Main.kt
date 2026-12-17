package com.yuha.picoretromuseum

import androidx.compose.ui.unit.dp
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.foundation.dsl.DefaultWindowContainer
import com.pico.spatial.ui.foundation.dsl.Form
import com.pico.spatial.ui.foundation.dsl.Immersion
import com.pico.spatial.ui.foundation.dsl.Placement
import com.pico.spatial.ui.foundation.dsl.SpatialAppScope
import com.pico.spatial.ui.foundation.dsl.Stage
import com.pico.spatial.ui.foundation.dsl.WindowContainer
import com.pico.spatial.ui.foundation.dsl.WindowContainerSize
import com.pico.spatial.ui.platform.LengthUnit
import com.pico.spatial.ui.platform.resize.ContainerResizeRestriction
import com.pico.spatial.ui.platform.resize.ContainerResizeType
import com.pico.spatial.ui.platform.resize.VolumeBasePanelType
import com.yuha.picoretromuseum.platform.DockControlWindowActivity
import com.yuha.picoretromuseum.platform.SpatialApplication
import com.yuha.picoretromuseum.platform.TvLeftWingWindowActivity
import com.yuha.picoretromuseum.platform.TvRightWingWindowActivity
import com.yuha.picoretromuseum.platform.VolumetricTvWindowActivity
import com.yuha.picoretromuseum.spatial3d.FullStageView
import com.yuha.picoretromuseum.spatial3d.VOLUMETRIC_TV_SKINS
import com.yuha.picoretromuseum.spatial3d.VolumetricTvWindow
import com.yuha.picoretromuseum.spatial3d.volumetricTvWindowId
import com.yuha.picoretromuseum.state.DOCK_CONTROL_WINDOW_ID
import com.yuha.picoretromuseum.state.RETRO_MUSEUM_STAGE_ID
import com.yuha.picoretromuseum.state.TV_LEFT_WING_WINDOW_ID
import com.yuha.picoretromuseum.state.TV_RIGHT_WING_WINDOW_ID
import com.yuha.picoretromuseum.ui.ingame.DockControlPlanarWindow
import com.yuha.picoretromuseum.ui.ingame.InGameLeftControlWing
import com.yuha.picoretromuseum.ui.ingame.InGameRightUtilityWing
import com.yuha.picoretromuseum.ui.planar.PlanarMuseumRoot

/**
 * Spatial entry point binding:
 * 1. Detached 2D Planar WindowContainer (Home Timeline, Category Amiibo, Game Detail & 2D Control Hub)
 * 2. 8 Dedicated 2D-Mode 3D Volumetric TV WindowContainers — each Form.Volumetric container is sized
 *    specifically to its TV / Handheld / Switch / Arcade physical W×H×D proportions with UniformResizable scaling
 * 3. Full MR Passthrough Stage (Default MR Passthrough, Console-Themed 3D Docks, 4-Stage LIFO Selection, Mario ? Block & Spatial Audio)
 */
fun mainApp(scope: SpatialAppScope) =
    with(scope) {
        val controller = SpatialApplication.controller(context)
        DefaultWindowContainer {
            PicoTheme {
                PlanarMuseumRoot(controller = controller)
            }
        }
        WindowContainer(
            id = DOCK_CONTROL_WINDOW_ID,
            form = Form.Planar,
            defaultSize = WindowContainerSize(880.dp, 540.dp),
            resizeType = ContainerResizeType.Automatic,
            enableMaterialBackground = false,
            targetActivity = DockControlWindowActivity::class.java,
            placement = { Placement.none() },
        ) {
            PicoTheme {
                DockControlPlanarWindow(controller = controller)
            }
        }
        WindowContainer(
            id = TV_LEFT_WING_WINDOW_ID,
            form = Form.Planar,
            defaultSize = WindowContainerSize(348.dp, 486.dp),
            resizeType = ContainerResizeType.Automatic,
            enableMaterialBackground = false,
            targetActivity = TvLeftWingWindowActivity::class.java,
            placement = {
                val tvAnchor = containers.firstOrNull { it.id == volumetricTvWindowId(controller.tvSkin) }
                    ?: containers.firstOrNull { it.id.startsWith("Space1UPVolTv_") }
                if (tvAnchor != null) Placement.left(tvAnchor, 48.dp) else Placement.none()
            },
        ) {
            PicoTheme {
                androidx.compose.runtime.DisposableEffect(Unit) {
                    onDispose {
                        controller.tvWingsVisible = false
                    }
                }
                InGameLeftControlWing(
                    controller = controller,
                    is3DMode = false,
                    onEjectOrExit = {
                        controller.tvWingsVisible = false
                        controller.exit2DWindowGameplay()
                    },
                    onSwitchMode = {},
                )
            }
        }
        WindowContainer(
            id = TV_RIGHT_WING_WINDOW_ID,
            form = Form.Planar,
            defaultSize = WindowContainerSize(404.dp, 486.dp),
            resizeType = ContainerResizeType.Automatic,
            enableMaterialBackground = false,
            targetActivity = TvRightWingWindowActivity::class.java,
            placement = {
                val tvAnchor = containers.firstOrNull { it.id == volumetricTvWindowId(controller.tvSkin) }
                    ?: containers.firstOrNull { it.id.startsWith("Space1UPVolTv_") }
                if (tvAnchor != null) Placement.right(tvAnchor, 48.dp) else Placement.none()
            },
        ) {
            PicoTheme {
                androidx.compose.runtime.DisposableEffect(Unit) {
                    onDispose {
                        controller.tvWingsVisible = false
                    }
                }
                InGameRightUtilityWing(controller = controller)
            }
        }
        VOLUMETRIC_TV_SKINS.forEach { tvSkin ->
            val (w, h, d) = tvSkin.volumetricContainerSizeMeters(1.0f)
            WindowContainer(
                id = volumetricTvWindowId(tvSkin),
                form = Form.Volumetric,
                defaultSize = WindowContainerSize(w, h, d, LengthUnit.Meters),
                resizeType = ContainerResizeType.Automatic,
                defaultResizeRestriction = ContainerResizeRestriction.UniformResizable,
                enableMaterialBackground = false,
                defaultVolumeBasePanelType = VolumeBasePanelType.None,
                targetActivity = VolumetricTvWindowActivity::class.java,
                placement = { Placement.none() },
            ) {
                PicoTheme {
                    VolumetricTvWindow(controller = controller, fixedSkin = tvSkin)
                }
            }
        }
        Stage(
            id = RETRO_MUSEUM_STAGE_ID,
            immersion = Immersion.Default,
        ) {
            PicoTheme {
                FullStageView(controller = controller)
            }
        }
    }
