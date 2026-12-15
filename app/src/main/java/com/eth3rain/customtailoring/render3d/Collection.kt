package com.eth3rain.customtailoring.render3d

import com.eth3rain.customtailoring.domain.*
import kotlin.math.*

/** Fixed identity, fitted torso. Template coordinates and garment dimensions are cm. */
internal fun studioBody(body: FittedSoma): List<SomaPart> {
    if(body.ab)return listOf(SomaPart(body.surface,0xffe4af96,true,"Fitted body"))
    val h=body.size.height
    val (p,src)=body.surface
    val dst=IntArray(src.size)
    var n=0
    for(i in src.indices step 3) {
        if((p[3*src[i]+1]+p[3*src[i+1]+1]+p[3*src[i+2]+1])/3 > .857f*h) continue
        for(j in 0..2) dst[n++]=src[i+j]
    }
    val neck=grid(18,80,true) { t,u ->
        val a=u*6.2831853f
        Vec3(h*(.021f+.011f*t*t)*sin(a),h*(.888f-.05f*t),h*(.009f*(1-t)+(.022f+.013f*t*t)*cos(a)))
    }
    return listOf(SomaPart(SurfaceMesh(p,dst.copyOf(n)),0xffe8b59d,true,"Fitted body"),
        SomaPart(neck,0xffe8b59d,true,"Neck"))
}

internal fun collection(body:FittedSoma,s:SomaStyle,layers:List<SurfaceMesh>,run:ClothRun):SomaOutfit {
    val h=body.size.height
    val gown=s.category==GarmentCategory.DRESS
    val jacket=s.category==GarmentCategory.JACKET || s.tux
    val cut=if(gown) s.copy(length=h*.286f,hemGirth=s.waistGirth?:body.size.waist+s.ease+4f)
        else s
    val top=SomaShirt.fit(body,cut,layers,run)
    val extras=top.details.filter { it.name in setOf("Collar band","Armhole seam","Hem facing") || jacket && it.name=="Cuff" }.toMutableList()
    if(s.beige){
        val front=SurfaceDepth(top.pieces.take(2))
        val y0=front.top(0f)-.65f
        val span=min(y0-top.hemY-1f,h*.39f)
        val scale=min(1f,span/53f)
        val waist=y0-span*.5f
        extras+=SomaPart(grid(48,16){v,u->
            front.point(-5.1f*v+(2*u-1)*5.7f*(1-v),y0+(waist-y0)*v,.22f)
        },0xfffaf7f1,true,"Blouse insert")
        val face=SomaShirtTrim.tone(s.color,1.04f,2f)
        val seam=SomaShirtTrim.tone(s.color,.81f,0f)
        for(sign in listOf(-1f,1f)){
            val lapel=grid(64,16){v,u->
                val notch=3.5f*(1-abs(v-.21875f)*22).coerceAtLeast(0f)
                val inner=sign*5.6f*(1-v)-5.1f*v
                val width=(8f+3f*sin(v*3.14f)-notch)*(1-v)
                front.point(inner+sign*width*u,y0+(waist-y0)*v+scale*u*(1-v)*2.2f,
                    .52f+.48f*sin(u*3.14159f)+.24f*sign)
            }
            extras+=SomaPart(lapel,face,true,"A lapel")
            fun pocket(v:Float,u:Float,lift:Float)=front.point(sign*(7.3f+u*(9.1f-.75f*v*v*v*v)),waist-scale*(9f+10f*v-.65f*u),lift)
            extras+=SomaPart(grid(18,18){v,u->pocket(v,u,.37f)},face,true,"Patch pocket")
            extras+=SomaPart(grid(2,18){v,u->pocket(.012f*v,u,.46f)},seam,true,"Pocket stitch")
            for(i in -1..1){
                val button=grid(10,24,true){v,u->front.point(sign*4.6f+.83f*v*sin(6.283f*u),waist+scale*(i*6.7f+.83f*v*cos(6.283f*u)),1.56f-.27f*v*v)}
                extras+=SomaPart(button,0xff322e2b,true,"Horn button",roughness=.36f)
            }
        }
        extras+=SomaPart(grid(36,3){v,u->front.point(-5.1f+.18f*u,waist+(top.hemY+.35f-waist)*v,.4f)},seam,true,"Overlap")
    }else if(jacket){
        val front=SurfaceDepth(top.pieces.take(2))
        val y0=if(s.tux)front.top(h*.052f)-1f else front.top(0f)-.6f
        val stop=if(s.tux)h*.677f else max(top.hemY+4f,y0-h*.147f)
        val facing=if(s.tux)SomaShirtTrim.tone(s.color,1.48f,10f) else SomaShirtTrim.tone(s.color,1.17f,7f)
        for(sign in listOf(-1f,1f)){
            val lapel=grid(38,12){v,u->
                val width=((if(s.tux).049f else .041f)*(1-v)+.003f)*h
                val inner=(if(s.tux).047f else .037f)*h*(1-v)
                val notch=.013f*h*(1-abs(v-.17f)*28).coerceAtLeast(0f)
                front.point(sign*(inner+u*(width-notch)),y0+v*(stop-y0)+u*h*.016f*(1-v),.48f+.31f*sin(u*3.14159f))
            }
            extras+=SomaPart(lapel,facing,true,"Notched lapel",roughness=if(s.tux).36f else .8f)
            val flap=grid(5,20){v,u-> front.point(sign*h*(.028f+.05f*u),stop-4.2f+1.3f*u-2.7f*v,.55f)}
            if(!s.tux)extras+=SomaPart(flap,facing,true,"Welt flap")
        }
        extras+=SomaPart(grid(36,3){v,u->front.point((u-.5f)*.55f,top.hemY+.6f+v*(stop-top.hemY-.6f),.32f)},facing,true,"Jacket edge")
        if(s.tux)for(sign in listOf(-1f,1f))for(i in 0..2){
            val y=stop+4.1f-i*5.45f
            val button=grid(9,24,true){v,u->front.point(sign*(4.2f-i*.45f)+.74f*v*sin(6.283f*u),y+.74f*v*cos(6.283f*u),1.05f-.32f*v*v)}
            extras+=SomaPart(button,0xffdbc49f,true,"Gilt button",roughness=.28f)
        } else for(i in 0..1){
            val y=stop-i*6.4f
            val button=grid(7,20,true){v,u->front.point(.86f*v*sin(6.283f*u),y+.86f*v*cos(6.283f*u),.85f-.13f*v*v)}
            extras+=SomaPart(button,0xffc7a477,true,"Brass")
        }
    }
    if(!gown)return top.copy(details=extras)
    val waist=h*(if(body.ab).616f else .611f)
    val drop=(s.length-h*(if(body.ab).226f else .258f)).coerceIn(.135f*h,.555f*h)
    val w=max(body.size.waist+s.ease+4f,s.waistGirth?:0f)
    val hip=body.size.hip*.211f+1.86f
    val flare=max(hip+3f,(s.hemGirth?:210f)/5.8f)
    fun skirt(v:Float,u:Float,lift:Float):Vec3 {
        val a=-u*6.2831853f
        val shape=ramp(v*drop/h,0f,.098f)
        val folds=(if(s.tux).33f else 1f)*v*(1.14f*cos(16*a+v)+.73f*sin(9*a+v)+.57f*cos(24*a))
        val x=w*.19f+if(s.tux).35f else 1.7f
        val z=w*.159f+1.48f
        val dr=(flare-hip)*v*v+folds+lift
        return Vec3((x+(hip-x)*shape+dr)*sin(a),waist-v*drop+.56f*v*v*cos(16*a),(z+(.826f*hip-z)*shape+dr*.89f)*cos(a)-shape)
    }
    val skirt=grid(62,112,true){v,u->skirt(v,u,0f)}
    extras+=SomaPart(grid(8,112,true){v,u->skirt(v*3.2f/drop,u,.48f)},SomaShirtTrim.tone(s.color,.61f,3f),true,"Satin sash",roughness=.35f)
    extras+=SomaPart(grid(3,112,true){v,u->skirt((v*.44f+1.3f)/drop,u,.66f)},0xffe1c899,true,"Waist piping")
    return top.copy(pieces=top.pieces+skirt,hemY=waist-drop,details=extras)
}

// Sample the rear silhouette in centimetres before generating rings.
// Keep the front plane in place while tapering from seat to thigh.
private fun rearProfile(body:FittedSoma): (Float)->Float {
    val h=body.size.height
    val samples=FloatArray(101){Float.POSITIVE_INFINITY}
    val p=body.surface.points
    for(i in p.indices step 3){
        val row=(100*p[i+1]/h).roundToInt()
        if(row in 4..60 && abs(p[i])<body.size.hip*.19f)
            samples[row]=min(samples[row],p[i+2])
    }
    val envelope=FloatArray(101){i->
        (max(0,i-1)..min(100,i+1)).minOf{samples[it]}.let{if(it.isFinite())it else -h*.09f}
    }
    return {y->
        val t=(100*y/h).coerceIn(5f,59f)
        val j=t.toInt()
        val back=envelope[j]+(envelope[j+1]-envelope[j])*(t-j)
        back*ramp(.56f-y/h,0f,.085f)-h*.10f*(1-ramp(.56f-y/h,0f,.085f))
    }
}

internal fun companionSkirt(body:FittedSoma,s:SomaStyle,hem:Float):SomaPart {
    val size=body.size
    val b=s.lower
    val top=if(b==null)min(size.height*.603f,hem+7f) else min(size.height*.603f,hem+7f)
    val bottom=if(b==null)min(top-12f,size.height*.296f) else min(top-2f,max(size.height*.054f,size.height*.603f-b.length))
    val rear=rearProfile(body)
    val skirt=grid(42,96,true){v,u->
        val y=top+(bottom-top)*v
        val a=-6.2831853f*u
        val t=ramp(size.height*.61f-y,0f,size.height*.092f)
        val w=size.waist*.201f+1.4f
        val hip=size.hip*.205f+if(body.ab).75f else 1.84f
        val flare=if(b==null)3.4f else max(.2f,b.opening/5.75f-hip)
        val fold=if(b?.kind==Bottom.PLEAT)1.25f*cos(24*a)+.29f*cos(48*a) else if(s.beige && b?.kind==Bottom.A_LINE).10f*cos(12*a) else .46f*cos(12*a)
        val show=if(b==null)1f else if(body.ab)ramp(hem-y,.2f,8f) else ramp(hem-y,-1.8f,3.5f)
        val r=w+(hip-w)*t+(flare*v*v+v*fold+(b?.ease?:0f)/6.283f)*show-(1f-show)*1.3f+if(b==null||body.ab)0f else ramp(.535f*size.height-y,0f,8f)*(2.15f-1.45f*v)
        // Straight skirt follows the hip instead of flaring at the overlap.
        if(body.ab && s.beige && b?.kind==Bottom.A_LINE){
            val edge=hip-.48f+(b.ease-3f)/6.28f
            val dr=(b.opening-116f)/5.75f*ramp(hem-y,0f,max(5f,hem-bottom))
            val radius=w+(edge-w)*t+dr+fold*v
            val depth=radius*.81f+.57f
            val lift=(rear(y)-3.6f-.16f*b.ease+depth+.88f*t).coerceIn(0f,depth*.84f)
            return@grid Vec3(radius*sin(a),y,depth*cos(a)-.88f*t+lift*.5f*(1f-cos(a)))
        }
        // Retain thigh clearance under the overlapping jacket, fading towards the hem.
        val clearance=if(body.ab && b!=null)ramp(hem-y,-6f,0f)*(1f-ramp(hem-y,1f,15f)) else 0f
        Vec3((r+.47f*clearance)*sin(a),y,(r*.809f+.55f)*cos(a)-1.05f*t+3.3f*clearance*max(0f,cos(a)))
    }
    return SomaPart(skirt,if(s.category==GarmentCategory.JACKET) SomaShirtTrim.tone(s.color,.82f,0f) else 0xff38344e,true,"Companion skirt")
}

// Maintain the full front/back arc over the hip even when a long hem falls below the pelvis.
internal fun supportHem(body:FittedSoma, style:SomaStyle, panels:List<SurfaceMesh>){
    if(style.category==GarmentCategory.DRESS)return
    val size=body.size
    val h=size.height
    val hip=size.hip*.205f+if(body.ab && style.beige)1.86f else if(body.ab)1.36f else if(style.category==GarmentCategory.BLOUSE)1.65f else 3.48f
    val w=size.waist*.201f+2.3f
    val rear=rearProfile(body)
    val seat=rear(h*.48f)
    val heights=FloatArray(SomaShirt.LOWER){row->
        val at=3*(row*SomaShirt.ACROSS+40)+1
        (panels[0].points[at]+panels[1].points[at])*.5f
    }
    for((side,mesh) in panels.withIndex()){
        val p=mesh.points
        for(row in 0 until SomaShirt.LOWER){
            val start=3*row*SomaShirt.ACROSS
            val mid=heights[row]
            val amount=ramp(.615f-mid/h,0f,.052f)
            if(amount<=0f)continue
            val reach=ramp(.61f-mid/h,0f,.098f)
            val radius=max(w+(hip-w)*reach,(style.hemGirth?:0f)/5.67f*reach)
            for(col in 0..80){
                val i=start+3*col
                val sign=if(side==0)1f else -1f
                val angle=(col-40)*PI.toFloat()/80f
                val spread=radius+(.32f*cos(14*angle))*reach
                val x=sign*spread*sin(angle)
                val depth=spread*.817f+.67f
                // A woven jacket bridges the seat instead of tracing the gluteal fold.
                val fall=ramp(.54f-mid/h,0f,.155f)
                val back=seat-3.4f+fall*3.5f
                val lift=if(style.beige && body.ab)(back+depth+1.05f*reach).coerceIn(0f,depth*.74f)*ramp(.612f-mid/h,0f,.064f) else 0f
                val z=sign*depth*cos(angle)-1.05f*reach+lift*.5f*(1f-sign*cos(angle))
                p[i]+=(x-p[i])*amount
                p[i+2]+=(z-p[i+2])*amount
                p[i+1]+=(mid-p[i+1])*amount*.82f
            }
        }
    }
}
