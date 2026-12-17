package com.yuha.picoretromuseum.lab

import com.pico.spatial.core.ecs.BoundingBox
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MaterialCullingMode
import com.pico.spatial.core.ecs.resource.MeshIndexSizeType
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.MeshVertexAttribute
import com.pico.spatial.core.ecs.resource.MeshVertexAttributeType
import com.pico.spatial.core.ecs.resource.RawMesh
import com.pico.spatial.core.ecs.resource.RawMeshDescriptorBuilder
import com.pico.spatial.core.ecs.resource.RawMeshStreamAttribute
import com.pico.spatial.core.ecs.resource.RawMeshStreamLayout
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector3
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Single GPU Batch Draw Call (1 dynamic interleaved RawMesh, zero textures) Hyperspace Streak Engine.
 *
 * Strictly pure white (#FFFFFF) geometric diamond needles at 90fps:
 * - Interleaved vertex layout [POSITION(3) + NORMAL(3) + UV0(2) + COLOR(4)] = 48 bytes/vertex.
 *   Explicit pure-white COLOR (1, 1, 1, 1) prevents uninitialized/rainbow attribute binding while
 *   requiring only 1 single FloatArray ByteBuffer upload per frame (< 1ms CPU).
 * - UnlitMaterial(BlendingMode.TRANSPARENT) with Color4(1, 1, 1, 1) and ToneMapping disabled.
 * - 75% of rays focus through the viewer's forward 110-deg cone toward/around the eyes; 25% surround 360 deg.
 */
class HyperspaceStreakEngine {

    companion object {
        const val MAX_QUADS = 1800
        private const val VERTICES_PER_QUAD = 4
        private const val INDICES_PER_QUAD = 6
        private const val VERTEX_STRIDE_BYTES = 48 // pos(12) + normal(12) + uv0(8) + color(16)
        private const val FLOATS_PER_VERTEX = 12
        private const val FLOATS_PER_QUAD = VERTICES_PER_QUAD * FLOATS_PER_VERTEX
        private const val MAX_VERTICES = MAX_QUADS * VERTICES_PER_QUAD
        private const val MAX_INDICES = MAX_QUADS * INDICES_PER_QUAD

        private const val MIN_RADIUS_M = 0.14f
        private const val MAX_RADIUS_M = 6.20f
        private const val LOD1_STAR_COUNT = 300
    }

    private val vertexFloatScratch = FloatArray(MAX_VERTICES * FLOATS_PER_VERTEX)
    private var prevWrittenQuads: Int = MAX_QUADS
    private var lastStaticCamX: Float = Float.NaN
    private var lastStaticCamY: Float = Float.NaN
    private var lastStaticCamZ: Float = Float.NaN
    private var lastStaticPanX: Float = Float.NaN
    private var lastStaticPanY: Float = Float.NaN
    private var lastStaticPanZ: Float = Float.NaN

    // Local-basis unit direction templates (X=right, Y=up, Z=toward viewer from vanishing point)
    private val localDirX = FloatArray(MAX_QUADS)
    private val localDirY = FloatArray(MAX_QUADS)
    private val localDirZ = FloatArray(MAX_QUADS)

    // World-space direction vectors updated per warp based on HMD forwardDir
    private val dirX = FloatArray(MAX_QUADS)
    private val dirY = FloatArray(MAX_QUADS)
    private val dirZ = FloatArray(MAX_QUADS)

    private val radius = FloatArray(MAX_QUADS)
    private val initialRadius = FloatArray(MAX_QUADS)
    private val speedFactor = FloatArray(MAX_QUADS)
    private val halfWidth = FloatArray(MAX_QUADS)

    // Distant L3 LOD1 starfield offsets (> 3.5m for adjacent A-Z zones)
    private val lod1X = FloatArray(LOD1_STAR_COUNT)
    private val lod1Y = FloatArray(LOD1_STAR_COUNT)
    private val lod1Z = FloatArray(LOD1_STAR_COUNT)
    private val lod1Size = FloatArray(LOD1_STAR_COUNT)

    var meshResource: MeshResource? = null
        private set
    var material: UnlitMaterial? = null
        private set
    var entity: ModelEntity? = null
        private set

    var isWarping: Boolean = false
        private set
    var warpDirection: WarpDirection = WarpDirection.FORWARD
        private set
    var warpElapsedSec: Float = 0f
        private set
    var warpDurationSec: Float = 1.80f
        private set
    var warpProgress: Float = 0f
        private set
    var activeWarpParticleCount: Int = 1200
        private set
    var streakMultiplier: Float = 1.25f
        private set

    var originX: Float = 0f
        private set
    var originY: Float = 1.35f
        private set
    var originZ: Float = -1.45f
        private set

    var lastUpdateCpuMs: Float = 0f
        private set
    var activeRenderedQuads: Int = 0
        private set
    var currentPhaseLabel: String = "静谧把玩态 (0 ms 粒子开销)"
        private set

    private var hasSwappedLayerMidWarp = false
    private var lastAppliedMaterialOpacity: Float = -1f

    init {
        initInterleavedScratchDefaults()
        seedParticleTemplates()
        seedLod1Stars()
        alignDirectionsToForward(Vector3(0f, 0f, -1f))
    }

    private fun initInterleavedScratchDefaults() {
        val arr = vertexFloatScratch
        for (v in 0 until MAX_VERTICES) {
            val o = v * FLOATS_PER_VERTEX
            arr[o] = 0f
            arr[o + 1] = -80f
            arr[o + 2] = 0f
            arr[o + 3] = 0f
            arr[o + 4] = 0f
            arr[o + 5] = 1f
            arr[o + 6] = 0.5f
            arr[o + 7] = 0.5f
            arr[o + 8] = 1f
            arr[o + 9] = 1f
            arr[o + 10] = 1f
            arr[o + 11] = 1f
        }
    }

    private fun setMaterialOpacityIfChanged(alpha: Float) {
        val clamped = alpha.coerceIn(0f, 1f)
        if (abs(clamped - lastAppliedMaterialOpacity) > 0.004f) {
            lastAppliedMaterialOpacity = clamped
            material?.setOpacity(clamped)
        }
    }

    private fun seedParticleTemplates() {
        val rng = Random(20261122)
        val frontConeCount = (MAX_QUADS * 0.75f).toInt()
        for (i in 0 until MAX_QUADS) {
            var lx: Float
            var ly: Float
            var lz: Float
            if (i < frontConeCount) {
                // 75%: Radiate from vanishing point within a ~110-deg forward cone toward & around viewer (+Z in local basis)
                val theta = rng.nextFloat() * (2.0 * PI).toFloat()
                val sinAlpha = 0.20f + rng.nextFloat().pow(0.75f) * 0.66f
                val cosAlpha = sqrt((1f - sinAlpha * sinAlpha).coerceAtLeast(0f))
                lx = sinAlpha * cos(theta)
                ly = sinAlpha * sin(theta) * 0.85f
                lz = cosAlpha
            } else {
                // 25%: Full 360-deg surrounding starfield rays
                val theta = rng.nextFloat() * (2.0 * PI).toFloat()
                val cosPhi = 2f * rng.nextFloat() - 1f
                val sinPhi = sqrt((1f - cosPhi * cosPhi).coerceAtLeast(0f))
                lx = sinPhi * cos(theta)
                ly = cosPhi * 0.80f
                lz = sinPhi * sin(theta)
            }
            val invLen = 1f / sqrt(lx * lx + ly * ly + lz * lz).coerceAtLeast(1e-4f)
            localDirX[i] = lx * invLen
            localDirY[i] = ly * invLen
            localDirZ[i] = lz * invLen

            val r0 = MIN_RADIUS_M + rng.nextFloat().pow(1.25f) * (MAX_RADIUS_M - MIN_RADIUS_M)
            initialRadius[i] = r0
            radius[i] = r0
            speedFactor[i] = 0.70f + rng.nextFloat() * 0.90f
            // Bold 6mm ~ 11mm shoulder half-width for vivid pure-white streaks without subpixel aliasing
            halfWidth[i] = 0.006f + rng.nextFloat() * 0.005f
        }
    }

    private fun seedLod1Stars() {
        val rng = Random(19860221)
        for (i in 0 until LOD1_STAR_COUNT) {
            val angle = rng.nextFloat() * (2.0 * PI).toFloat()
            val dist = 3.65f + rng.nextFloat() * 4.15f
            lod1X[i] = cos(angle) * dist
            lod1Y[i] = 0.45f + rng.nextFloat() * 2.15f
            lod1Z[i] = sin(angle) * dist - 1.2f
            lod1Size[i] = 0.011f + rng.nextFloat() * 0.011f
        }
    }

    private fun alignDirectionsToForward(forwardDir: Vector3) {
        val fLen = sqrt(forwardDir.x * forwardDir.x + forwardDir.y * forwardDir.y + forwardDir.z * forwardDir.z)
            .coerceAtLeast(1e-4f)
        // Local +Z points back from the vanishing point toward the viewer (-forwardDir)
        val bzX = -forwardDir.x / fLen
        val bzY = -forwardDir.y / fLen
        val bzZ = -forwardDir.z / fLen

        // Build orthonormal right = normalize(cross(worldUp, bz))
        var rx = bzZ
        val ry = 0f
        var rz = -bzX
        val rLen = sqrt(rx * rx + rz * rz)
        if (rLen < 1e-3f) {
            rx = 1f
            rz = 0f
        } else {
            rx /= rLen
            rz /= rLen
        }
        // up = cross(bz, right)
        val ux = bzY * rz - bzZ * ry
        val uy = bzZ * rx - bzX * rz
        val uz = bzX * ry - bzY * rx

        for (i in 0 until MAX_QUADS) {
            val lx = localDirX[i]
            val ly = localDirY[i]
            val lz = localDirZ[i]
            dirX[i] = rx * lx + ux * ly + bzX * lz
            dirY[i] = ry * lx + uy * ly + bzY * lz
            dirZ[i] = rz * lx + uz * ly + bzZ * lz
        }
    }

    /**
     * Allocates 1 dynamic interleaved RawMesh (POSITION+NORMAL+UV0+COLOR) with pure white UnlitMaterial.
     * Must be called on MainThread inside SpatialView initial block.
     */
    fun buildEntity(): ModelEntity {
        val mat = UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
            setBaseColor(Color4(1f, 1f, 1f, 1f))
            setCullingMode(MaterialCullingMode.NONE)
            setDepthWrite(false)
            setDepthTest(true)
            setApplyToneMapping(false)
            setOpacity(1f)
        }
        material = mat

        val mesh = RawMeshDescriptorBuilder().use { builder ->
            builder
                .streamLayout(
                    RawMeshStreamLayout(
                        bufferSlot = 0,
                        baseOffset = 0,
                        stride = VERTEX_STRIDE_BYTES,
                    )
                )
                .streamAttribute(
                    RawMeshStreamAttribute(
                        attribute = MeshVertexAttribute.POSITION,
                        valueType = MeshVertexAttributeType.FLOAT3,
                        isNormalized = false,
                        recordByteOffset = 0,
                        streamLayoutIndex = 0,
                    )
                )
                .streamAttribute(
                    RawMeshStreamAttribute(
                        attribute = MeshVertexAttribute.NORMAL,
                        valueType = MeshVertexAttributeType.FLOAT3,
                        isNormalized = false,
                        recordByteOffset = 12,
                        streamLayoutIndex = 0,
                    )
                )
                .streamAttribute(
                    RawMeshStreamAttribute(
                        attribute = MeshVertexAttribute.UV0,
                        valueType = MeshVertexAttributeType.FLOAT2,
                        isNormalized = false,
                        recordByteOffset = 24,
                        streamLayoutIndex = 0,
                    )
                )
                .streamAttribute(
                    RawMeshStreamAttribute(
                        attribute = MeshVertexAttribute.COLOR,
                        valueType = MeshVertexAttributeType.FLOAT4,
                        isNormalized = false,
                        recordByteOffset = 32,
                        streamLayoutIndex = 0,
                    )
                )
                .vertexCount(MAX_VERTICES)
                .indexCount(MAX_INDICES)
                .indexType(MeshIndexSizeType.UNSIGNED_SHORT)
                .isDynamic(true)
                .boundingBox(
                    BoundingBox(
                        center = Vector3(0f, 0f, 0f),
                        halfExtent = Vector3(20f, 20f, 20f),
                    )
                )
                .addSubMesh(
                    indexStart = 0,
                    indexCount = MAX_INDICES,
                    materialIndex = 0,
                    name = "hyperspace_pure_white_batch",
                )
                .build()
                .use { descriptor ->
                    RawMesh.create(descriptor).use { raw ->
                        raw.populateVertexBuffer(0) { buf ->
                            buf.order(ByteOrder.nativeOrder())
                            val fb = buf.asFloatBuffer()
                            fb.position(0)
                            fb.put(vertexFloatScratch, 0, vertexFloatScratch.size)
                            true
                        }
                        raw.populateIndicesBuffer { buf ->
                            buf.order(ByteOrder.nativeOrder())
                            var idxByte = 0
                            for (q in 0 until MAX_QUADS) {
                                val base = (q * 4).toShort()
                                val b1 = (base + 1).toShort()
                                val b2 = (base + 2).toShort()
                                val b3 = (base + 3).toShort()
                                buf.putShort(idxByte, base)
                                buf.putShort(idxByte + 2, b1)
                                buf.putShort(idxByte + 4, b2)
                                buf.putShort(idxByte + 6, base)
                                buf.putShort(idxByte + 8, b2)
                                buf.putShort(idxByte + 10, b3)
                                idxByte += 12
                            }
                            true
                        }
                        MeshResource.createWithRawMesh(raw, "hyperspace_pure_white_raw")
                    }
                }
        }
        meshResource = mesh

        val model = ModelEntity(mesh, mat).apply {
            enabled = false
        }
        entity = model
        return model
    }

    fun startWarp(
        direction: WarpDirection,
        origin: Vector3,
        forwardDir: Vector3,
        particleCount: Int,
        durationSec: Float,
        streakMult: Float,
    ) {
        warpDirection = direction
        originX = origin.x
        originY = origin.y
        originZ = origin.z
        alignDirectionsToForward(forwardDir)

        activeWarpParticleCount = particleCount.coerceIn(200, MAX_QUADS - LOD1_STAR_COUNT)
        warpDurationSec = durationSec.coerceIn(0.8f, 3.5f)
        streakMultiplier = streakMult.coerceIn(0.4f, 3.0f)
        warpElapsedSec = 0f
        warpProgress = 0f
        hasSwappedLayerMidWarp = false
        isWarping = true

        if (direction == WarpDirection.FORWARD) {
            for (i in 0 until activeWarpParticleCount) {
                radius[i] = MIN_RADIUS_M + (initialRadius[i] - MIN_RADIUS_M) * 0.48f
            }
        } else {
            for (i in 0 until activeWarpParticleCount) {
                radius[i] = 0.65f + (initialRadius[i] / MAX_RADIUS_M) * (MAX_RADIUS_M - 0.65f)
            }
        }

        entity?.enabled = true
        setMaterialOpacityIfChanged(1f)
    }

    fun stepFrame(
        dtRaw: Float,
        camPos: Vector3,
        showLod1Stars: Boolean,
        zonePanOffset: Vector3,
        onMidpointLayerSwap: () -> Unit,
        onWarpFinished: () -> Unit,
    ) {
        val dt = dtRaw.coerceIn(0.001f, 0.05f)
        val mesh = meshResource ?: return
        val ent = entity ?: return

        if (!isWarping && !showLod1Stars) {
            if (ent.enabled) ent.enabled = false
            lastUpdateCpuMs = 0f
            activeRenderedQuads = 0
            currentPhaseLabel = "静谧把玩态 (0 ms 粒子开销)"
            return
        }

        val tStartNs = System.nanoTime()
        if (!ent.enabled) ent.enabled = true

        var warpQuads = 0
        var speedMps = 0f
        var streakScale = 0f
        var globalOpacity = 1f

        if (isWarping) {
            warpElapsedSec += dt
            val u = (warpElapsedSec / warpDurationSec).coerceIn(0f, 1f)
            warpProgress = u

            val peakVelocity = 16.5f
            if (u < 0.222f) {
                val p = u / 0.222f
                val ease = if (p <= 0f) 0f else 2f.pow(7f * (p - 1f))
                speedMps = 0.8f + peakVelocity * 0.38f * ease
                streakScale = (0.20f + 0.55f * ease) * streakMultiplier
                globalOpacity = (0.45f + 0.55f * (p * p)).coerceIn(0f, 1f)
                currentPhaseLabel = if (warpDirection == WarpDirection.FORWARD) {
                    "2:23→2:24 纯白光粒触发起速 (${(u * 100).toInt()}%)"
                } else {
                    "逆向纯白光粒倒吸起速 (${(u * 100).toInt()}%)"
                }
            } else if (u < 0.611f) {
                val p = (u - 0.222f) / (0.611f - 0.222f)
                val expo = 2f.pow(5.5f * (p - 1f))
                speedMps = peakVelocity * (0.38f + 0.62f * expo)
                streakScale = (0.75f + 0.90f * expo) * streakMultiplier
                globalOpacity = 1f
                currentPhaseLabel = if (warpDirection == WarpDirection.FORWARD) {
                    "2:24→2:24.8 纯白径向拉丝峰值"
                } else {
                    "逆向纯白径向倒吸峰值"
                }
            } else {
                if (!hasSwappedLayerMidWarp) {
                    hasSwappedLayerMidWarp = true
                    onMidpointLayerSwap()
                }
                val p = (u - 0.611f) / (1f - 0.611f)
                val brake = (1f - p).coerceIn(0f, 1f)
                val brakeCubic = brake * brake * brake
                speedMps = 0.05f + peakVelocity * brakeCubic
                streakScale = (0.015f + 1.50f * brakeCubic) * streakMultiplier
                globalOpacity = if (u < 0.88f) 1f else ((1f - u) / 0.12f).coerceIn(0f, 1f)
                currentPhaseLabel = if (u < 0.86f) {
                    "2:25→2:26 急减速定格 · 新层实体浮现"
                } else {
                    "2:26 纯白细小光点柔和淡出"
                }
            }

            warpQuads = activeWarpParticleCount
            setMaterialOpacityIfChanged(if (showLod1Stars) globalOpacity.coerceAtLeast(0.75f) else globalOpacity)
        } else {
            setMaterialOpacityIfChanged(0.90f)
            currentPhaseLabel = "L3 漫游态 · 纯白远景星点 (1 Draw Call)"
        }

        val dirSign = warpDirection.sign.toFloat()
        val lod1Quads = if (showLod1Stars) LOD1_STAR_COUNT else 0
        val totalActive = (warpQuads + lod1Quads).coerceAtMost(MAX_QUADS)
        activeRenderedQuads = totalActive

        val camX = camPos.x
        val camY = camPos.y
        val camZ = camPos.z

        if (!isWarping && showLod1Stars && prevWrittenQuads == totalActive) {
            val dCam = abs(camX - lastStaticCamX) + abs(camY - lastStaticCamY) + abs(camZ - lastStaticCamZ)
            val dPan = abs(zonePanOffset.x - lastStaticPanX) + abs(zonePanOffset.y - lastStaticPanY) + abs(zonePanOffset.z - lastStaticPanZ)
            if (dCam < 0.002f && dPan < 0.002f) {
                lastUpdateCpuMs = 0f
                return
            }
        }

        val scratch = vertexFloatScratch

        // 1. Write pure white geometric diamond needles into interleaved FloatArray (normal/uv0/color fixed pure white)
        for (i in 0 until warpQuads) {
            val dx = dirX[i]
            val dy = dirY[i]
            val dz = dirZ[i]
            val sp = speedFactor[i]
            val vNow = speedMps * sp

            var r = radius[i] + dirSign * vNow * dt
            if (dirSign > 0f) {
                if (r > MAX_RADIUS_M) {
                    r = MIN_RADIUS_M + ((r - MAX_RADIUS_M) % (MAX_RADIUS_M - MIN_RADIUS_M))
                }
            } else {
                if (r < MIN_RADIUS_M) {
                    r = MAX_RADIUS_M - ((MIN_RADIUS_M - r) % (MAX_RADIUS_M - MIN_RADIUS_M))
                }
            }
            radius[i] = r

            val hx = originX + dx * r
            val hy = originY + dy * r
            val hz = originZ + dz * r

            val hw = halfWidth[i] * (0.85f + 0.35f * (r / MAX_RADIUS_M))
            val minDotLen = hw * 2.2f
            val rawLen = vNow * 0.036f * streakScale
            val streakLen = rawLen.coerceIn(minDotLen, 0.96f)

            val vx = dx * dirSign
            val vy = dy * dirSign
            val vz = dz * dirSign
            val tx = hx - vx * streakLen
            val ty = hy - vy * streakLen
            val tz = hz - vz * streakLen

            val shoulderT = if (streakLen > minDotLen * 1.4f) 0.76f else 0.50f
            val mx = tx + (hx - tx) * shoulderT
            val my = ty + (hy - ty) * shoulderT
            val mz = tz + (hz - tz) * shoulderT

            val toCamX = camX - hx
            val toCamY = camY - hy
            val toCamZ = camZ - hz
            var sx = vy * toCamZ - vz * toCamY
            var sy = vz * toCamX - vx * toCamZ
            var sz = vx * toCamY - vy * toCamX
            var sLenSq = sx * sx + sy * sy + sz * sz
            if (sLenSq < 1e-6f) {
                sx = -vz; sy = 0f; sz = vx
                sLenSq = sx * sx + sz * sz
                if (sLenSq < 1e-6f) {
                    sx = 1f; sy = 0f; sz = 0f; sLenSq = 1f
                }
            }
            val invSLen = hw / sqrt(sLenSq)
            sx *= invSLen
            sy *= invSLen
            sz *= invSLen

            writeDiamondQuadScratch(
                arr = scratch,
                quadIndex = i,
                x0 = tx, y0 = ty, z0 = tz,
                x1 = mx + sx, y1 = my + sy, z1 = mz + sz,
                x2 = hx, y2 = hy, z2 = hz,
                x3 = mx - sx, y3 = my - sy, z3 = mz - sz,
            )
        }

        // 2. Write distant L3 LOD1 pure white diamond stars (> 3.2m)
        for (k in 0 until lod1Quads) {
            val qIdx = warpQuads + k
            val px = lod1X[k] + zonePanOffset.x
            val py = lod1Y[k] + zonePanOffset.y
            val pz = lod1Z[k] + zonePanOffset.z

            val dx = px - camX
            val dy = py - camY
            val dz = pz - camZ
            val distSq = dx * dx + dy * dy + dz * dz
            if (distSq < 3.2f * 3.2f) {
                writeCollapsedQuadScratch(scratch, qIdx)
            } else {
                val invD = 1f / sqrt(distSq)
                val fwdX = dx * invD
                val fwdY = dy * invD
                val fwdZ = dz * invD
                var rx = fwdZ
                var rz = -fwdX
                val rLen = sqrt(rx * rx + rz * rz).coerceAtLeast(1e-4f)
                rx /= rLen
                rz /= rLen
                val ux = -fwdY * rz
                val uy = fwdX * rz - fwdZ * rx
                val uz = fwdY * rx
                val s = lod1Size[k]
                writeDiamondQuadScratch(
                    arr = scratch,
                    quadIndex = qIdx,
                    x0 = px - ux * s, y0 = py - uy * s, z0 = pz - uz * s,
                    x1 = px + rx * s, y1 = py, z1 = pz + rz * s,
                    x2 = px + ux * s, y2 = py + uy * s, z2 = pz + uz * s,
                    x3 = px - rx * s, y3 = py, z3 = pz - rz * s,
                )
            }
        }

        // 3. Collapse previously active tail quads if count shrank
        val quadsToUpload = if (totalActive < prevWrittenQuads) {
            for (q in totalActive until prevWrittenQuads) {
                writeCollapsedQuadScratch(scratch, q)
            }
            prevWrittenQuads
        } else {
            totalActive
        }
        prevWrittenQuads = totalActive
        val floatsToUpload = quadsToUpload * FLOATS_PER_QUAD

        mesh.updateRawMeshVertexBuffer(0) { buf ->
            buf.order(ByteOrder.nativeOrder())
            val fb = buf.asFloatBuffer()
            fb.position(0)
            fb.put(scratch, 0, floatsToUpload)
            true
        }

        if (!isWarping && showLod1Stars) {
            lastStaticCamX = camX
            lastStaticCamY = camY
            lastStaticCamZ = camZ
            lastStaticPanX = zonePanOffset.x
            lastStaticPanY = zonePanOffset.y
            lastStaticPanZ = zonePanOffset.z
        }

        lastUpdateCpuMs = (System.nanoTime() - tStartNs) / 1_000_000f

        if (isWarping && warpElapsedSec >= warpDurationSec) {
            isWarping = false
            warpProgress = 1f
            onWarpFinished()
        }
    }

    private fun writeDiamondQuadScratch(
        arr: FloatArray,
        quadIndex: Int,
        x0: Float, y0: Float, z0: Float,
        x1: Float, y1: Float, z1: Float,
        x2: Float, y2: Float, z2: Float,
        x3: Float, y3: Float, z3: Float,
    ) {
        val o = quadIndex * FLOATS_PER_QUAD
        arr[o] = x0; arr[o + 1] = y0; arr[o + 2] = z0
        arr[o + 12] = x1; arr[o + 13] = y1; arr[o + 14] = z1
        arr[o + 24] = x2; arr[o + 25] = y2; arr[o + 26] = z2
        arr[o + 36] = x3; arr[o + 37] = y3; arr[o + 38] = z3
    }

    private fun writeCollapsedQuadScratch(arr: FloatArray, quadIndex: Int) {
        val base = quadIndex * FLOATS_PER_QUAD
        for (v in 0 until VERTICES_PER_QUAD) {
            val o = base + v * FLOATS_PER_VERTEX
            arr[o] = 0f; arr[o + 1] = -80f; arr[o + 2] = 0f
        }
    }

    fun release() {
        runCatching { entity?.destroy() }
        runCatching { meshResource?.close() }
        entity = null
        meshResource = null
        material = null
    }
}
