package com.eth3rain.customtailoring.render3d

import com.eth3rain.customtailoring.domain.CollarType
import com.eth3rain.customtailoring.domain.SleeveType
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

private val pi = PI.toFloat()
private fun blend(a: Float, b: Float, t: Float) = a + (b - a) * t

/** 衬衫用前后衣片与独立袖筒构成，人体只提供尺寸和穿着余量的下限。 */
internal object SomaShirt {
    internal const val LOWER = 38
    private const val UPPER = 26
    internal const val ACROSS = 81

    fun fit(body: FittedSoma, style: SomaStyle, layers: List<SurfaceMesh> = emptyList(), run: ClothRun = ClothRun()): SomaOutfit {
        val cut = Shirting(body, style, layers)
        val front = grid(LOWER + UPPER + 1, ACROSS) { v, u -> cut.panel(2f * u - 1f, v * (LOWER + UPPER), 1f) }
        val back = grid(LOWER + UPPER + 1, ACROSS) { v, u -> cut.panel(1f - 2f * u, v * (LOWER + UPPER), -1f) }
        cut.settle(front, 1f)
        cut.settle(back, -1f)
        val bodice = listOf(front, back)
        cut.balance(bodice)
        run.simulate(bodice, body, layers, style)
        if(body.size.sex==com.eth3rain.customtailoring.domain.Sex.FEMALE) supportHem(body,style,bodice)
        val sleeves = if (style.sleeve == SleeveType.SLEEVELESS) emptyList()
        else body.arms.mapIndexed { index, arm -> cut.sleeve(arm, if (index == 0) 1f else -1f) }
        val seam = SomaShirtTrim.tone(style.color, .84f, 1f)
        val facing = SomaShirtTrim.tone(style.color, .94f, 5f)
        val details = buildList {
            for (sleeve in sleeves) {
                add(SomaPart(sleeve.cuff, facing, true, "Cuff", roughness = .91f))
                add(SomaPart(sleeve.seam, seam, true, "Armhole seam", roughness = .92f))
            }
            cut.neckBand()?.let { add(SomaPart(it, facing, true, "Collar band", roughness = .9f)) }
            add(SomaPart(cut.hemFacing(bodice), facing, true, "Hem facing"))
            add(SomaPart(cut.yoke(back), seam, true, "Back yoke seam"))
            if (style.category == com.eth3rain.customtailoring.domain.GarmentCategory.SHIRT || style.collar == CollarType.TURNDOWN) addAll(SomaShirtTrim.fit(bodice, style, cut.h, front.points[3*(ACROSS/2)+1]))
        }
        return SomaOutfit(bodice + sleeves.map { it.shell }, sleeves.firstOrNull()?.reach, cut.hem, details)
    }

    private data class Sleeve(val shell: SurfaceMesh, val cuff: SurfaceMesh, val seam: SurfaceMesh, val reach: Float)

    private class Shirting(private val body: FittedSoma, private val style: SomaStyle, layers: List<SurfaceMesh>) {
        val h = body.size.height
        private val shoulder = max(
            (style.shoulderWidth ?: .242f * h) * .5f,
            body.arms.maxOf { abs(it.first().x) } + h * .018f,
        )
        private val capY = body.arms.map { it.first().y }.average().toFloat() + h * (if(body.ab).035f else .041f)
        private val neckY = h * (if(body.ab).842f else .869f)
        val hem = (neckY - style.length).coerceIn(.20f * h, capY - .17f * h)
        private val underarm = (capY - style.armhole.coerceIn(.104f * h, .162f * h)).coerceAtLeast(hem + h * .045f)
        private val neckX = ((style.collarGirth ?: h * .228f) / (2f * pi) * 1.17f).coerceIn(h * .0305f, h * .056f)
        private val neckZ = neckX * .98f
        private val neckCenter = scan(h * (if(body.ab).832f else .849f), h * .010f, neckX * .78f).center
        private val chestDepth = scan(h * .719f, h * .019f, h * .083f).forward
        private val chest = style.chestGirth ?: body.size.chest + style.ease
        private val hemGirth = style.hemGirth ?: max(chest, body.size.hip + style.ease)
        private val clothFold = .23f + style.fabric.drape.toFloat() * .55f
        private val bodyDepth by lazy {
            val skin=body.surface
            if(!body.ab)SurfaceDepth(listOf(skin)+layers) else {
                val t=skin.triangles
                val masked=IntArray(t.size)
                var n=0
                for(i in t.indices step 3){
                    if(skin.points[t[i]*3+1]<h*.742f && body.armInfluence[t[i]]+body.armInfluence[t[i+1]]+body.armInfluence[t[i+2]]>1.2f)continue
                    for(k in 0..2)masked[n++]=t[i+k]
                }
                SurfaceDepth(listOf(SurfaceMesh(skin.points,masked.copyOf(n)))+layers)
            }
        }
        private val waistY = (h * (if(body.ab).64f else .605f)).coerceIn(hem + (underarm - hem) * .26f, underarm - (underarm - hem) * .17f)
        private val hipY = (h * .523f).coerceIn(hem + (waistY - hem) * .25f, hem + (waistY - hem) * .81f)
        private val torso = listOf(
            hem to section(hem + 1.8f, hemGirth),
            hipY to section(hipY, blend(hemGirth, chest, .18f)),
            waistY to section(waistY, style.waistGirth ?: blend(hemGirth, chest, .50f)),
            underarm to section(underarm, chest),
            (underarm + h * .041f) to section(underarm + h * .041f, chest),
        )

        // 在固定袖窿、肩线、下摆边界下松弛深度。跨过胸前凹陷，避免直接复制皮肤。
        fun settle(mesh: SurfaceMesh, side: Float) {
            val p = mesh.points
            val floor = FloatArray(p.size / 3) { i ->
                val k = 3*i
                val surface = bodyDepth.at(p[k], p[k+1], side)
                min(p[k+2]*side, surface + .68f)
            }
            val pitch = ACROSS*3
            val next = p.copyOf()
            repeat(28) {
                for (row in 1 until LOWER+UPPER) for (col in 1 until ACROSS-1) {
                    val i = row*ACROSS+col
                    val k = 3*i+2
                    val avg = .25f*(p[k-3]+p[k+3]+p[k-pitch]+p[k+pitch])
                    next[k] = side * max(floor[i], side * blend(p[k], avg, .78f))
                }
                next.copyInto(p)
            }
            // 重力方向的局部垂褶，边界处衰减为零。
            for (row in 0 until LOWER) for (col in 1 until ACROSS-1) {
                val k = 3*(row*ACROSS+col)
                val a = p[k]/h
                val t = row.toFloat()/LOWER
                val fall = (1f-ramp(t,.15f,.86f))*ramp(abs(a),.008f,.035f)*(1f-ramp(abs(a),.073f,.091f))
                val fold = cos(a*254f + 2.5f*t + side) + .42f*cos(a*411f - 5f*t)
                p[k+2] = side*max(floor[k/3],side*p[k+2]+fall*clothFold*fold*.40f)
            }
        }

        // 前后片共用缩放量。下摆沿弧线量长；腰线按水平截面量长。
        // 迭代后再投影至净体外侧，过紧的输入优先保留人体空间。
        fun balance(parts: List<SurfaceMesh>) {
            val waist = style.waistGirth ?: return
            val mid = ((waistY-hem)/(underarm-hem)*LOWER).coerceIn(1f, LOWER-1f)
            val rows = (0..LOWER).map { row ->
                val list = parts.map { it.points }
                val base = row*ACROSS*3
                val fromHem = (row/mid).coerceIn(0f,1f)
                val up = ramp(row.toFloat(),mid,LOWER.toFloat())
                val target = blend(blend(hemGirth,waist,fromHem*fromHem*(2f-fromHem)),chest,up)
                val weight = 1f-ramp(row.toFloat(),LOWER*.78f,LOWER.toFloat())
                fun length(): Float {
                    var result = 0f
                    for (p in list) for (c in 1 until ACROSS) {
                        val i = base + 3*c
                        val dx = p[i]-p[i-3]
                        val dy = p[i+1]-p[i-2]
                        val dz = p[i+2]-p[i-1]
                        result += sqrt(dx*dx+dy*dy+dz*dz)
                    }
                    return result
                }
                1f+((target/length()).coerceIn(.895f,1.065f)-1f)*weight
            }
            for ((index,part) in parts.withIndex()) {
                val p = part.points
                val side = if (index==0) 1f else -1f
                for (row in 0 until LOWER) {
                    val scale = (rows[max(0,row-1)]+2f*rows[row]+rows[row+1])*.25f
                    for (c in 0 until ACROSS) {
                        val k = (row*ACROSS+c)*3
                        p[k] *= scale
                        p[k+2] *= scale
                        val margin = .58f + .26f*(1f-ramp(p[k+1],h*.562f,h*.605f))
                        val skin = bodyDepth.at(p[k],p[k+1],side)
                        val safe = max(0f,skin+margin-side*p[k+2])
                        p[k+2] += side*safe*ramp(min(c,ACROSS-1-c).toFloat(),0f,5f)
                    }
                }
            }
        }

        fun panel(u: Float, row: Float, side: Float): Vec3 {
            val angle = u * pi / 2f
            val across = sin(angle)
            val crown = neckline(shoulder * across, side)
            val scoop = h * (if(body.ab).007f else .024f) * abs(across).pow(3)
            val top = (row - LOWER).coerceAtLeast(0f) / UPPER
            val y = if (row <= LOWER) blend(hem + scoop, underarm, row / LOWER) else blend(underarm, crown.y, top)
            val oval = at(y)
            val depth = (if (side > 0) oval.forward else oval.back) * cos(angle).coerceAtLeast(0f).pow(.97f)
            val hipEase = h * .002f * (1f - ramp(y, h * .563f, h * .604f))
            val gusset = .48f*ramp(abs(across),.78f,1f)*(1f-ramp(abs(y-underarm),0f,h*.044f))
            val x = across * (blend(oval.width + hipEase, shoulder, ramp(top, 0f, 1f)) + gusset)
            val sleeveOpening = sin(top * pi) * abs(across).pow(4) * h * .040f
            val fall = 1f - ramp(y, waistY, underarm + h * .033f)
            val verticalFolds = cos(15.6f * across + (y - hem) * .075f + side * .7f) +
                .42f * cos(28.5f * across - (y - hem) * .048f)
            val loose = min(1.25f, .63f + style.ease / 24f)
            val ripple = verticalFolds * .38f * fall * clothFold * loose *
                ramp(abs(across), .07f, .27f) * (1f - ramp(abs(across), .84f, .995f))
            // 前后腰省从胸点以下逐渐收进，延伸至髋部；随成衣胸腰差变化。
            val princess = (abs(across) - .535f) / .125f
            val intake = ((chest - (style.waistGirth ?: chest)) / 18f).coerceIn(0f, 1.25f)
            val dart = intake * (1f - ramp(abs(y-waistY), 0f, h*.119f)) *
                (1f - ramp(abs(princess), 0f, 1.5f))
            // 侧缝共享同一条空间曲线，斜褶只能改变衣片内部。
            val bias = .45f * sin(32f*across + .11f*y) * ramp(abs(across),.28f,.88f) *
                (1f - ramp(abs(across),.86f,1f)) *
                (1f-ramp(abs(y-underarm),0f,.092f*h))
            val draftDepth = oval.center + side * (depth + ripple + bias - dart)
            val z = blend(draftDepth, crown.z, ramp(top, .37f, 1f)) + side * sleeveOpening
            val space = bodyDepth.at(x, y, side)
            val seamEase = if (top > 0f) ramp(top, 0f, .14f) else 0f
            val joint = blend(1f, seamEase, ramp(abs(across), .946f, 1f))
            val margin = h * if (y < h * .571f) .0085f else .006f
            val clearance = max(0f, space + margin - z * side) * joint * (1f - ramp(top, .990f, 1f))
            return Vec3(x, y, z + side * clearance)
        }

        private fun neckline(x: Float, side: Float): Vec3 {
            val xAbs = abs(x)
            val open = sqrt((1f - (xAbs / neckX).pow(2)).coerceAtLeast(0f))
            val frontDrop = when (style.collar) {
                CollarType.STAND -> h * .024f
                CollarType.TURNDOWN -> h * .035f
                CollarType.ROUND -> h * .045f
                CollarType.NONE -> h * .050f
                CollarType.VNECK -> h * .091f * open
            }
            val drop = if (side > 0f) frontDrop else h * .009f
            val necklineEase = h * .003f * ramp(xAbs, neckX - h * .014f, neckX + h * .004f) *
                (1f - ramp(xAbs, neckX + h * .005f, neckX + h * .034f))
            val yBase = if (xAbs <= neckX) neckY - open * drop + h * .0042f * (1f - open)
            else max(blend(neckY + h*.004f, capY, ((xAbs-neckX)/(shoulder-neckX)).coerceIn(0f,1f)), shoulderTop(xAbs))
            val y = yBase + necklineEase + (if(body.ab) .65f*ramp(xAbs,neckX*.65f,neckX) else 0f) - h*(if(body.ab).001f else .013f)*(1f-ramp(xAbs,neckX,shoulder))
            val shoulderFall = ramp(xAbs, neckX, shoulder)
            val z = neckCenter + side * neckZ * open - h * (if(body.ab).008f else .028f) * shoulderFall
            val skin = if (open > 0f) bodyDepth.at(x, y, side) else Float.NEGATIVE_INFINITY
            val room = max(0f, skin + .66f - side * z) * ramp(open, 0f, .53f)
            return Vec3(x, y, z + side * room)
        }

        private val topSections by lazy {
            val counts = 26
            val p = body.surface.points
            List(counts + 1) { i ->
                val x = neckX + (shoulder - neckX) * i / counts
                var y = 0f
                for (j in body.armInfluence.indices) {
                    val k = 3 * j
                    if (abs(p[k + 1] - h * .825f) > h * .044f || abs(abs(p[k]) - x) > .66f) continue
                    y = max(y, p[k + 1])
                }
                min(neckY + h * .0042f, y + 1.31f)
            }
        }

        private fun shoulderTop(x: Float): Float {
            val section = ((x - neckX) / (shoulder - neckX)).coerceIn(0f, 1f) * topSections.lastIndex
            val start = min(section.toInt(), topSections.lastIndex - 1)
            return blend(topSections[start], topSections[start + 1], section - start)
        }

        fun neckBand(): SurfaceMesh? {
            val raise = when (style.collar) {
                CollarType.NONE -> return null
                CollarType.STAND -> h * .018f
                CollarType.TURNDOWN -> h * .014f
                CollarType.VNECK, CollarType.ROUND -> h * .005f
            }
            return grid(7, 80, wrap = true) { v, u ->
                val a = 2f * pi * u
                val p = neckline(neckX * cos(a), if (sin(a) >= 0f) 1f else -1f)
                // 领座的下沿叠在衣片里，转到侧面时能看见完整的折边。
                val rise = if (v < .24f) blend(-1.05f, 0f, v / .24f)
                else raise * min((v - .24f) / .58f, 1f)
                val turn = if (v < .83f) 1.055f - .031f * v else 1.025f - .075f * ((v - .83f) / .17f)
                Vec3(p.x * turn, p.y + rise - if (v > .83f) .13f else 0f, neckCenter + (p.z - neckCenter) * turn)
            }
        }

        fun hemFacing(parts: List<SurfaceMesh>): SurfaceMesh = combine(parts.mapIndexed { index, part ->
            val side = if (index == 0) 1f else -1f
            val p = part.points
            grid(4, ACROSS) { v, u ->
                val k = (u*(ACROSS-1)+.5f).toInt()*3
                fun at(i: Int) = blend(p[k+i],p[k+ACROSS*3+i],.45f*v)
                Vec3(at(0)*1.004f,at(1),at(2)+side*(.09f+.055f*sin(pi*v)))
            }
        })

        fun yoke(back: SurfaceMesh): SurfaceMesh {
            val surface = SurfaceDepth(listOf(back))
            return grid(3, ACROSS) { v, u ->
                val x = (u*2f-1f)*shoulder*.965f
                val y = capY-h*(.041f+.009f*sin(pi*u))+.18f*v
                val z = surface.at(x,y,-1f)
                if (z.isFinite()) Vec3(x,y,-z-.12f) else null
            }
        }

        fun sleeve(arm: List<Vec3>, side: Float): Sleeve {
            val (s, elbow, wrist) = arm
            val along = wrist - s
            val axis = along.unit()
            val up = Vec3(-axis.y * side, axis.x * side, 0f).unit()
            val towardFront = axis.cross(up) * side
            val elbowReach = (elbow - s).dot(axis)
            val wristReach = along.dot(axis)
            val short = style.sleeve == SleeveType.SHORT
            val extra = style.sleeveLength - h * .342f
            val offset = if (extra > 0f) extra / (1f + extra / 4.5f) else extra
            val end = (if(body.ab) (if(short)style.sleeveLength-3f else wristReach+offset).coerceAtMost(wristReach+3f) else if (short) style.sleeveLength else wristReach + offset).coerceAtLeast(h * .075f)
            val width = if (short) h * .010f else min(h * .030f, end * .17f)
            val join = end - width
            val bicep = (style.upperArm + 4.7f + style.ease * .42f) / (2f * pi)
            val cuff = max((style.cuffGirth ?: 22f) / (2f * pi), if (short) bicep * .78f else h * .0215f)
            val count = UPPER * 2
            val rail = armRail(s, axis, up, towardFront, wristReach, side)
            fun profile(d: Float): ArmSection {
                val section = d.coerceIn(0f, wristReach) / wristReach * rail.lastIndex
                val lo = section.toInt().coerceAtMost(rail.lastIndex - 1)
                return rail[lo].interpolate(rail[lo + 1], section - lo)
            }

            fun tube(d: Float, turn: Float, lip: Float = 0f): Vec3 {
                val angle = turn * 2f * pi
                val v = if (turn < .5f) turn * 2f else 2f - 2f * turn
                val edge = panel(side, LOWER + UPPER * v, if (turn < .5f) 1f else -1f)
                val start = (edge - s).dot(axis).coerceIn(0f, join * .89f)
                val reach = d + start * (1f - (d / join).coerceAtMost(1f))
                val sample = profile(reach)
                val center = s + axis * reach + up * sample.u + towardFront * sample.v
                val crease = 1f - ramp(abs(d - elbowReach + 2.1f), 1.2f, h * .038f)
                val fold = (if(body.ab).62f else 1f)*(cos(.94f * d + 2.6f * sin(angle) + side * .4f) + .30f * cos(1.74f * d - angle)) *
                    clothFold * crease * (.64f - .36f * cos(angle))
                val gather = ramp(d, join*.55f, join*.9f)*(1f-ramp(d,join*.92f,join))
                val radius = blend(bicep, cuff, ramp(d, join * .28f, join)) +
                    gather * (if(body.ab).64f else 1f)*(.86f+.31f*cos(8f*angle+d*.24f)) +
                    fold * (1f - ramp(d, join - 1.2f, join))
                val uRadius = max(radius * .94f, sample.ru) + lip
                val vRadius = max(radius * 1.06f, sample.rv) + lip
                val circle = center + up * (-cos(angle) * uRadius) + towardFront * (sin(angle) * vRadius)
                val attach = 1f - (1f - (d / min(h * .109f, join * .85f)).coerceAtMost(1f)).pow(2)
                val crown = .007f*h*sin(pi*attach)*v.pow(3)
                val p = edge * (1f - attach) + circle * attach + Vec3(0f,crown,0f)
                val cap = ramp(d, 0f, h * .012f) * (1f - ramp(d, h * .073f, h * .133f))
                if (cap <= 0f) return p
                val local = p - s
                val support = profile(local.dot(axis))
                val pu = local.dot(up) - support.u
                val pv = local.dot(towardFront) - support.v
                val radiusFromArm = sqrt((pu / (support.ru + .50f)).pow(2) + (pv / (support.rv + .50f)).pow(2))
                val correction = (1f / radiusFromArm.coerceAtLeast(.33f) - 1f).coerceIn(0f, 1.6f) * cap * (1f - .65f*ramp(v,.78f,1f))
                val outerEase = h * .0032f * cap * (.60f - .40f * cos(angle))
                return p + (up * pu + towardFront * pv) * correction + Vec3(side * outerEase, 0f, 0f)
            }
            val shell = grid(52, count, wrap = true) { t, around -> tube(join * t, around) }
            val band = grid(10, count, wrap = true) { t, around ->
                val d = blend(join, end, ramp(t, .1f, .88f)) - max(0f, t - .88f) * .75f
                val lip = (.20f + .09f * sin(pi*t)) * ramp(t, 0f, .12f) - .32f * ramp(t,.89f,1f)
                tube(d, around, lip)
            }
            val seam = grid(3, count, wrap = true) { t, around -> tube(.72f + .28f * t, around, .15f) }
            return Sleeve(shell, band, seam, end)
        }

        private data class ArmSection(val u: Float, val v: Float, val ru: Float, val rv: Float) {
            fun interpolate(other: ArmSection, t: Float) = ArmSection(
                blend(u, other.u, t), blend(v, other.v, t), blend(ru, other.ru, t), blend(rv, other.rv, t),
            )
        }

        /** 袖筒的尺寸来自袖片，给摆姿后偏离骨轴的前臂额外留空间。 */
        private fun armRail(s: Vec3, axis: Vec3, up: Vec3, front: Vec3, length: Float, side: Float): List<ArmSection> {
            val p = body.surface.points
            val samples = body.armInfluence.indices.mapNotNull { i ->
                val x = p[i * 3]
                if (body.armInfluence[i] < .58f || x * side < abs(s.x) - h * .035f) return@mapNotNull null
                val d = Vec3(x, p[i * 3 + 1], p[i * 3 + 2]) - s
                Vec3(d.dot(axis), d.dot(up), d.dot(front))
            }
            val stations = 16
            return List(stations + 1) { row ->
                val d = (row * length / stations).coerceIn(length * .13f, length - h * .013f)
                val region = samples.filter { abs(it.x - d) < h * .012f }
                if (region.isEmpty()) return@List ArmSection(0f, 0f, h * .031f, h * .031f)
                val loU = region.minOf { it.y }
                val hiU = region.maxOf { it.y }
                val loV = region.minOf { it.z }
                val hiV = region.maxOf { it.z }
                val u = (loU + hiU) / 2f
                val v = (loV + hiV) / 2f
                val ru = (hiU - loU) / 2f + h * .0045f
                val rv = (hiV - loV) / 2f + h * .0045f
                val envelope = region.maxOf {
                    val a = (it.y - u) / ru
                    val b = (it.z - v) / rv
                    sqrt(a * a + b * b)
                }.coerceAtLeast(1f)
                ArmSection(u, v, ru * envelope, rv * envelope)
            }
        }

        private fun at(y: Float): Oval {
            val index = torso.indexOfFirst { it.first >= y }
            if (index == 0) return torso.first().second
            if (index == -1) return torso.last().second
            val (bottom, a) = torso[index - 1]
            val (top, b) = torso[index]
            val fraction = (y - bottom) / (top - bottom)
            val t = blend(fraction, ramp(fraction, 0f, 1f), .73f)
            return Oval(blend(a.width, b.width, t), blend(a.forward, b.forward, t), blend(a.back, b.back, t), blend(a.center, b.center, t))
        }

        private fun scan(y: Float, tolerance: Float, widthLimit: Float = Float.POSITIVE_INFINITY): Oval {
            val p = body.surface.points
            var width = 2f
            var front = Float.NEGATIVE_INFINITY
            var back = Float.POSITIVE_INFINITY
            for (i in body.armInfluence.indices) {
                val j = 3 * i
                if (abs(p[j + 1] - y) > tolerance || body.armInfluence[i] > .34f || abs(p[j]) > widthLimit) continue
                width = max(width, abs(p[j]))
                front = max(front, p[j + 2])
                back = min(back, p[j + 2])
            }
            if (!front.isFinite()) return Oval(h * .086f, h * .053f, h * .053f, 0f)
            val depth = (front - back) * .5f
            return Oval(width, depth, depth, (front + back) * .5f)
        }

        private fun section(y: Float, girth: Float): Oval {
            val raw = scan(y, h * .013f, if (y >= h * .685f) h * .123f else Float.POSITIVE_INFINITY)
            val center = blend(raw.center, h * .002f, .38f)
            val steady = ramp(y, waistY - h * .025f, h * .688f)
            val depth = blend(raw.forward, chestDepth, steady * .84f) + abs(raw.center - center) + h * .009f
            var width = max(raw.width + h * .004f, girth / pi - depth)
            // 增加胸围时优先给衣片宽度，避免把胸前做成鼓包。
            repeat(3) {
                val perimeter = pi * (3f * (width + depth) - sqrt((3f * width + depth) * (width + 3f * depth)))
                width = max(raw.width + h * .004f, width + (girth - perimeter) / pi)
            }
            // 留量用于衣片宽度。局部贴合另由衣片的身体投影处理。
            return Oval(width, depth, depth, center)
        }
    }

    private data class Oval(val width: Float, val forward: Float, val back: Float, val center: Float)
}
