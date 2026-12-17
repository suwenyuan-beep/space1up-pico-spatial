package com.yuha.picoretromuseum.spatial3d

import com.pico.spatial.core.ecs.BoundingBox
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MaterialCullingMode
import com.pico.spatial.core.ecs.resource.MeshModel
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import com.yuha.picoretromuseum.model.ScreenCurvatureKind
import com.yuha.picoretromuseum.model.TvCurvedScreenMath
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Builds crisp procedural 3D ECS entities using PICO Spatial SDK 6.2.8 MeshResource & UnlitMaterial.
 * Zero dependency on external binary .usdz asset files ensures guaranteed 3D rendering stability.
 */
object ProceduralMeshFactory {

    class MeshBuilder {
        private val vertices = mutableListOf<Vector3>()
        private val indices = mutableListOf<Int>()
        private val uvs = mutableListOf<Vector2>()

        fun addQuad(
            p0: Vector3,
            p1: Vector3,
            p2: Vector3,
            p3: Vector3,
            u0: Float = 0f,
            v0: Float = 0f,
            u1: Float = 1f,
            v1: Float = 1f,
        ) {
            val base = vertices.size
            vertices.addAll(listOf(p0, p1, p2, p3))
            indices.addAll(listOf(base, base + 1, base + 2, base, base + 2, base + 3))
            uvs.addAll(listOf(Vector2(u0, v0), Vector2(u1, v0), Vector2(u1, v1), Vector2(u0, v1)))
        }

        fun addBox(width: Float, height: Float, depth: Float, cy: Float = 0f) {
            addBoxAt(0f, cy, 0f, width, height, depth)
        }

        fun addBoxAt(cx: Float, cy: Float, cz: Float, width: Float, height: Float, depth: Float) {
            val hx = width * 0.5f
            val hy = height * 0.5f
            val hz = depth * 0.5f
            val x0 = cx - hx
            val x1 = cx + hx
            val y0 = cy - hy
            val y1 = cy + hy
            val z0 = cz - hz
            val z1 = cz + hz
            // Front & Back
            addQuad(Vector3(x0, y0, z1), Vector3(x1, y0, z1), Vector3(x1, y1, z1), Vector3(x0, y1, z1))
            addQuad(Vector3(x1, y0, z0), Vector3(x0, y0, z0), Vector3(x0, y1, z0), Vector3(x1, y1, z0))
            // Left & Right
            addQuad(Vector3(x0, y0, z0), Vector3(x0, y0, z1), Vector3(x0, y1, z1), Vector3(x0, y1, z0))
            addQuad(Vector3(x1, y0, z1), Vector3(x1, y0, z0), Vector3(x1, y1, z0), Vector3(x1, y1, z1))
            // Top & Bottom
            addQuad(Vector3(x0, y1, z1), Vector3(x1, y1, z1), Vector3(x1, y1, z0), Vector3(x0, y1, z0))
            addQuad(Vector3(x0, y0, z0), Vector3(x1, y0, z0), Vector3(x1, y0, z1), Vector3(x0, y0, z1))
        }

        fun addBoxSidesOnly(width: Float, height: Float, depth: Float) {
            val hx = width * 0.5f; val hy = height * 0.5f; val hz = depth * 0.5f
            addQuad(Vector3(-hx, -hy, hz), Vector3(hx, -hy, hz), Vector3(hx, hy, hz), Vector3(-hx, hy, hz))
            addQuad(Vector3(hx, -hy, -hz), Vector3(-hx, -hy, -hz), Vector3(-hx, hy, -hz), Vector3(hx, hy, -hz))
            addQuad(Vector3(-hx, -hy, -hz), Vector3(-hx, -hy, hz), Vector3(-hx, hy, hz), Vector3(-hx, hy, -hz))
            addQuad(Vector3(hx, -hy, hz), Vector3(hx, -hy, -hz), Vector3(hx, hy, -hz), Vector3(hx, hy, hz))
        }

        fun addBoxTopBottomOnly(width: Float, height: Float, depth: Float) {
            val hx = width * 0.5f; val hy = height * 0.5f; val hz = depth * 0.5f
            addQuad(Vector3(-hx, hy, hz), Vector3(hx, hy, hz), Vector3(hx, hy, -hz), Vector3(-hx, hy, -hz))
            addQuad(Vector3(-hx, -hy, -hz), Vector3(hx, -hy, -hz), Vector3(hx, -hy, hz), Vector3(-hx, -hy, hz))
        }

        fun addFlatRing(innerRadius: Float, outerRadius: Float, segments: Int = 36) {
            for (i in 0 until segments) {
                val a0 = (2.0 * PI * i / segments).toFloat()
                val a1 = (2.0 * PI * (i + 1) / segments).toFloat()
                val p0 = Vector3(innerRadius * cos(a0), 0f, innerRadius * sin(a0))
                val p1 = Vector3(outerRadius * cos(a0), 0f, outerRadius * sin(a0))
                val p2 = Vector3(outerRadius * cos(a1), 0f, outerRadius * sin(a1))
                val p3 = Vector3(innerRadius * cos(a1), 0f, innerRadius * sin(a1))
                addQuad(p0, p1, p2, p3)
            }
        }

        /** Adds a full-bleed circular annular disc face in XY plane (open spindle hole, planar 0..1 UVs). */
        fun addDiscRingXY(innerRadius: Float, outerRadius: Float, segments: Int = 64) {
            val invR = 0.5f / outerRadius.coerceAtLeast(1e-5f)
            for (i in 0 until segments) {
                val a0 = (2.0 * PI * i / segments).toFloat()
                val a1 = (2.0 * PI * (i + 1) / segments).toFloat()
                val c0 = cos(a0); val s0 = sin(a0)
                val c1 = cos(a1); val s1 = sin(a1)
                val x0i = innerRadius * c0; val y0i = innerRadius * s0
                val x0o = outerRadius * c0; val y0o = outerRadius * s0
                val x1o = outerRadius * c1; val y1o = outerRadius * s1
                val x1i = innerRadius * c1; val y1i = innerRadius * s1
                val base = vertices.size
                vertices.addAll(
                    listOf(
                        Vector3(x0i, y0i, 0f),
                        Vector3(x0o, y0o, 0f),
                        Vector3(x1o, y1o, 0f),
                        Vector3(x1i, y1i, 0f),
                    ),
                )
                indices.addAll(listOf(base, base + 1, base + 2, base, base + 2, base + 3))
                uvs.addAll(
                    listOf(
                        Vector2(0.5f + x0i * invR, 0.5f + y0i * invR),
                        Vector2(0.5f + x0o * invR, 0.5f + y0o * invR),
                        Vector2(0.5f + x1o * invR, 0.5f + y1o * invR),
                        Vector2(0.5f + x1i * invR, 0.5f + y1i * invR),
                    ),
                )
            }
        }

        /**
         * Adds a subdivided curved surface over the normalized sub-domain [-activeScaleX, +activeScaleX] x
         * [-activeScaleY, +activeScaleY] while evaluating displacement on the parent curvature surface
         * so aspect-ratio letterboxing conforms identically to curved CRT / Trinitron / IMAX glass.
         */
        fun addCurvedScreenGrid(
            fullWidth: Float,
            fullHeight: Float,
            curvature: ScreenCurvatureKind,
            bulgeMeters: Float,
            activeScaleX: Float = 1f,
            activeScaleY: Float = 1f,
            zOffset: Float = 0f,
            cols: Int = 28,
            rows: Int = 20,
        ) {
            val baseVertex = vertices.size
            val hw = fullWidth * 0.5f
            val hh = fullHeight * 0.5f
            val sx = activeScaleX.coerceIn(0.25f, 1f)
            val sy = activeScaleY.coerceIn(0.25f, 1f)
            for (iy in 0..rows) {
                val tv = iy.toFloat() / rows.toFloat()
                val vNorm = (-1f + 2f * tv) * sy
                val py = vNorm * hh
                for (ix in 0..cols) {
                    val tu = ix.toFloat() / cols.toFloat()
                    val uNorm = (-1f + 2f * tu) * sx
                    val px = uNorm * hw
                    val pz = TvCurvedScreenMath.surfaceZ(uNorm, vNorm, curvature, bulgeMeters) + zOffset
                    vertices.add(Vector3(px, py, pz))
                    uvs.add(Vector2(tu, tv))
                }
            }
            val stride = cols + 1
            for (iy in 0 until rows) {
                for (ix in 0 until cols) {
                    val i00 = baseVertex + iy * stride + ix
                    val i10 = i00 + 1
                    val i11 = i00 + stride + 1
                    val i01 = i00 + stride
                    indices.addAll(listOf(i00, i10, i11, i00, i11, i01))
                }
            }
        }

        fun addUvSphere(radius: Float, latSegs: Int = 10, lonSegs: Int = 14) {
            for (lat in 0 until latSegs) {
                val t0 = PI * lat / latSegs - PI * 0.5
                val t1 = PI * (lat + 1) / latSegs - PI * 0.5
                val y0 = (sin(t0) * radius).toFloat()
                val r0 = (cos(t0) * radius).toFloat()
                val y1 = (sin(t1) * radius).toFloat()
                val r1 = (cos(t1) * radius).toFloat()
                for (lon in 0 until lonSegs) {
                    val p0 = 2.0 * PI * lon / lonSegs
                    val p1 = 2.0 * PI * (lon + 1) / lonSegs
                    val v00 = Vector3((cos(p0) * r0).toFloat(), y0, (sin(p0) * r0).toFloat())
                    val v10 = Vector3((cos(p1) * r0).toFloat(), y0, (sin(p1) * r0).toFloat())
                    val v11 = Vector3((cos(p1) * r1).toFloat(), y1, (sin(p1) * r1).toFloat())
                    val v01 = Vector3((cos(p0) * r1).toFloat(), y1, (sin(p0) * r1).toFloat())
                    addQuad(v00, v10, v11, v01)
                }
            }
        }

        fun addCylinderZ(radius: Float, length: Float, segments: Int = 12) {
            val hz = length * 0.5f
            for (i in 0 until segments) {
                val a0 = 2.0 * PI * i / segments
                val a1 = 2.0 * PI * (i + 1) / segments
                val x0 = (cos(a0) * radius).toFloat()
                val y0 = (sin(a0) * radius).toFloat()
                val x1 = (cos(a1) * radius).toFloat()
                val y1 = (sin(a1) * radius).toFloat()
                addQuad(
                    Vector3(x0, y0, -hz),
                    Vector3(x1, y1, -hz),
                    Vector3(x1, y1, hz),
                    Vector3(x0, y0, hz),
                )
            }
        }

        fun buildResource(name: String): MeshResource {
            val minV = Vector3(vertices.minOf { it.x }, vertices.minOf { it.y }, vertices.minOf { it.z })
            val maxV = Vector3(vertices.maxOf { it.x }, vertices.maxOf { it.y }, vertices.maxOf { it.z })
            val bounds = BoundingBox(
                center = (minV + maxV) * 0.5f,
                halfExtent = (maxV - minV) * 0.5f + Vector3(0.01f),
            )
            return MeshResource.createWithMeshModel(
                model = MeshModel(
                    positions = vertices,
                    triangleIndices = indices,
                    uv0 = uvs,
                ),
                bounds = bounds,
                name = name,
            )
        }
    }

    fun colorMaterial(argbHex: Long, opacity: Float = 1f): UnlitMaterial {
        val a = ((argbHex ushr 24) and 0xFF) / 255f
        val r = ((argbHex ushr 16) and 0xFF) / 255f
        val g = ((argbHex ushr 8) and 0xFF) / 255f
        val b = (argbHex and 0xFF) / 255f
        return UnlitMaterial.create().apply {
            setBaseColor(Color4(r, g, b, a.coerceAtLeast(0.01f)))
            setCullingMode(MaterialCullingMode.NONE)
            if (opacity < 1f) {
                setBlendingMode(BlendingMode.FADE)
                setOpacity(opacity)
                setDepthWrite(false)
            }
        }
    }

    fun boxEntity(
        name: String,
        width: Float,
        height: Float,
        depth: Float,
        colorHex: Long,
        opacity: Float = 1f,
    ): Pair<Entity, MeshResource> {
        val builder = MeshBuilder().apply { addBox(width, height, depth) }
        val res = builder.buildResource(name)
        val mat = colorMaterial(colorHex, opacity)
        return ModelEntity(res, mat) to res
    }

    fun sphereEntity(
        name: String,
        radius: Float,
        colorHex: Long,
        opacity: Float = 1f,
    ): Pair<Entity, MeshResource> {
        val builder = MeshBuilder().apply { addUvSphere(radius) }
        val res = builder.buildResource(name)
        val mat = colorMaterial(colorHex, opacity)
        return ModelEntity(res, mat) to res
    }

    fun cylinderBoltEntity(
        name: String,
        radius: Float,
        length: Float,
        colorHex: Long,
        opacity: Float = 1f,
    ): Pair<Entity, MeshResource> {
        val builder = MeshBuilder().apply { addCylinderZ(radius, length) }
        val res = builder.buildResource(name)
        val mat = colorMaterial(colorHex, opacity)
        return ModelEntity(res, mat) to res
    }

    fun ringEntity(
        name: String,
        innerR: Float,
        outerR: Float,
        colorHex: Long,
        opacity: Float = 0.72f,
    ): Pair<Entity, MeshResource> {
        val builder = MeshBuilder().apply { addFlatRing(innerR, outerR) }
        val res = builder.buildResource(name)
        val mat = colorMaterial(colorHex, opacity)
        return ModelEntity(res, mat) to res
    }

    fun curvedScreenMeshResource(
        name: String,
        fullWidth: Float,
        fullHeight: Float,
        curvature: ScreenCurvatureKind,
        bulgeMeters: Float,
        activeScaleX: Float = 1f,
        activeScaleY: Float = 1f,
        zOffset: Float = 0f,
    ): MeshResource = MeshBuilder().apply {
        addCurvedScreenGrid(
            fullWidth = fullWidth,
            fullHeight = fullHeight,
            curvature = curvature,
            bulgeMeters = bulgeMeters,
            activeScaleX = activeScaleX,
            activeScaleY = activeScaleY,
            zOffset = zOffset,
        )
    }.buildResource(name)

    fun curvedBackdropEntity(
        name: String,
        fullWidth: Float,
        fullHeight: Float,
        curvature: ScreenCurvatureKind,
        bulgeMeters: Float,
        colorHex: Long = 0xFF060A12,
    ): Pair<Entity, MeshResource> {
        val res = curvedScreenMeshResource(
            name = name,
            fullWidth = fullWidth,
            fullHeight = fullHeight,
            curvature = curvature,
            bulgeMeters = bulgeMeters,
            activeScaleX = 1f,
            activeScaleY = 1f,
            zOffset = 0f,
        )
        val mat = colorMaterial(colorHex, opacity = 1f)
        return ModelEntity(res, mat) to res
    }

    fun curvedScreenEntity(
        name: String,
        fullWidth: Float,
        fullHeight: Float,
        curvature: ScreenCurvatureKind,
        bulgeMeters: Float,
        activeScaleX: Float = 1f,
        activeScaleY: Float = 1f,
        initialTexture: TextureResource? = null,
        existingMaterial: UnlitMaterial? = null,
    ): Triple<Entity, MeshResource, UnlitMaterial> {
        val res = curvedScreenMeshResource(
            name = name,
            fullWidth = fullWidth,
            fullHeight = fullHeight,
            curvature = curvature,
            bulgeMeters = bulgeMeters,
            activeScaleX = activeScaleX,
            activeScaleY = activeScaleY,
            zOffset = 0.0028f,
        )
        val mat = existingMaterial ?: UnlitMaterial.create().apply {
            setBaseColor(Color4(1f, 1f, 1f, 1f))
            setCullingMode(MaterialCullingMode.NONE)
            initialTexture?.let { setBaseColorTexture(it) }
        }
        return Triple(ModelEntity(res, mat), res, mat)
    }

    fun screenQuadEntity(
        name: String,
        width: Float,
        height: Float,
        initialTexture: TextureResource?,
    ): Triple<Entity, MeshResource, UnlitMaterial> = curvedLabelEntity(
        name = name,
        width = width,
        height = height,
        curveDropMeters = 0f,
        initialTexture = initialTexture,
    )

    /**
     * Zero-offset cartridge label mesh. When [curveDropMeters] > 0 (e.g. arched SFC cartridge),
     * curves smoothly back along -Z as z(nx) = -curveDropMeters * nx^2 (center at z=0, edges at -curveDropMeters).
     */
    fun curvedLabelEntity(
        name: String,
        width: Float,
        height: Float,
        curveDropMeters: Float = 0f,
        initialTexture: TextureResource? = null,
        segments: Int = 16,
    ): Triple<Entity, MeshResource, UnlitMaterial> {
        val hx = width * 0.5f
        val hy = height * 0.5f
        val segs = if (curveDropMeters > 1e-5f) segments.coerceAtLeast(2) else 1
        val builder = MeshBuilder().apply {
            for (i in 0 until segs) {
                val u0 = i.toFloat() / segs
                val u1 = (i + 1).toFloat() / segs
                val nx0 = u0 * 2f - 1f
                val nx1 = u1 * 2f - 1f
                val x0 = -hx + u0 * width
                val x1 = -hx + u1 * width
                val z0 = -curveDropMeters * nx0 * nx0
                val z1 = -curveDropMeters * nx1 * nx1
                addQuad(
                    Vector3(x0, -hy, z0),
                    Vector3(x1, -hy, z1),
                    Vector3(x1, hy, z1),
                    Vector3(x0, hy, z0),
                    u0 = u0,
                    v0 = 0f,
                    u1 = u1,
                    v1 = 1f,
                )
            }
        }
        val res = builder.buildResource(name)
        val mat = UnlitMaterial.create().apply {
            setBaseColor(Color4(1f, 1f, 1f, 1f))
            setCullingMode(MaterialCullingMode.NONE)
            initialTexture?.let { setBaseColorTexture(it) }
        }
        return Triple(ModelEntity(res, mat), res, mat)
    }

    /** Full-bleed circular CD disc label face (open center spindle hole, edge-to-edge disc artwork). */
    fun discRingQuadEntity(
        name: String,
        innerRadius: Float,
        outerRadius: Float,
        initialTexture: TextureResource?,
        segments: Int = 64,
    ): Triple<Entity, MeshResource, UnlitMaterial> {
        val builder = MeshBuilder().apply {
            addDiscRingXY(innerRadius = innerRadius, outerRadius = outerRadius, segments = segments)
        }
        val res = builder.buildResource(name)
        val mat = UnlitMaterial.create().apply {
            setBaseColor(Color4(1f, 1f, 1f, 1f))
            setCullingMode(MaterialCullingMode.NONE)
            initialTexture?.let { setBaseColorTexture(it) }
        }
        return Triple(ModelEntity(res, mat), res, mat)
    }
}
