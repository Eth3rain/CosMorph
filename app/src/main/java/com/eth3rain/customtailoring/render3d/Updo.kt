package com.eth3rain.customtailoring.render3d

import kotlin.math.*

/** 根据头部包围盒定位束发，避开后领。 */
internal fun updo(body: FittedSoma): List<SomaPart> {
    val p = body.surface.points
    val h = body.size.height
    val band = body.armInfluence.indices.filter { p[3*it+1] in h*.939f..h*.964f }
    if (band.isEmpty()) return emptyList()
    val w = band.maxOf { abs(p[it*3]) } + .96f
    val back = band.minOf { p[it*3+2] }
    val front = band.maxOf { p[it*3+2] }
    val z = (back + front) * .5f
    val depth = (front - back) * .5f + 1.45f
    val tau = (2*PI).toFloat()
    val cap = grid(44, 128, true) { t, u ->
        val a = -u*tau
        val face = cos(a)
        val line = 1.79f - .86f*face + .23f*sin(a)*max(0f,face) + .1f*cos(4*a)
        val b = .008f + t*line
        val ridge = .09f*cos(25*a+4*b) + .12f*cos(9*a+2*b)
        val radius = sin(b)*(1f + ridge*.1f - .19f*ramp(t,.94f,1f))
        Vec3(w*radius*sin(a),h*.945f + (h*.055f+1.55f)*cos(b), z+depth*radius*face)
    }
    val bun = grid(40, 72, true) { t, u ->
        val a = -tau*u
        val b = .005f + 3.13f*t
        val radius = w*(.60f+.019f*cos(11*a+4*b))*sin(b)
        Vec3(radius*sin(a), h*.946f + w*.55f*cos(b),back - w*.31f + radius*cos(a))
    }
    return listOf(SomaPart(combine(listOf(cap,bun)),0xFF392B2C,true,"Updo"))
}
