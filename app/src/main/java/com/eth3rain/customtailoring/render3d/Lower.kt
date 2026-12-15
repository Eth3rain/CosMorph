package com.eth3rain.customtailoring.render3d
import com.eth3rain.customtailoring.domain.*
import kotlin.math.*
internal enum class Bottom(val title:String,val len:Float,val width:Float,val skirt:Boolean=false){
 STRAIGHT("直筒裤",93f,43f),WIDE("阔腿裤",94f,65f),SHORTS("短裤",41f,57f),
 A_LINE("半身裙",52f,138f,true),PLEAT("百褶裙",58f,175f,true),LONG("长裙",85f,210f,true)
}
internal data class Lower(val kind:Bottom=Bottom.A_LINE,val length:Float=kind.len,val ease:Float=4f,
 val opening:Float=kind.width,val color:Long=0xff38344e,val fabric:Fabric=Fabric.BLEND){
 init{
    require(length in 32f..115f){"下装长度范围 32–115 cm"}
    require(ease in 0f..20f){"下装松量范围 0–20 cm"}
    require(if(kind.skirt)opening in 100f..260f else opening in 30f..87f){"裙摆围 100–260 cm，裤脚围 30–87 cm"}
 }
 fun part(body:FittedSoma,s:SomaStyle,n:FloatArray,hem:Float):SomaPart{
    val mesh=if(kind.skirt)companionSkirt(body,s,hem).mesh else {
        val cut=s.copy(category=GarmentCategory.TROUSER,length=length,ease=ease*.46f,lower=null)
        val shape=SomaClothes.fit(body,cut,n).pieces.single()
        val h=body.size.height
        val p=shape.points
        val end=max(h*.054f,h*.603f-length)
        val raw=body.surface.points
        val centers=Array(48){j->
            var left=100f;var right=0f;var front=-100f;var back=100f
            for(k in raw.indices step 3){
                if(abs(raw[k+1]-h*j*.01f)>h*.016f || abs(raw[k])>h*.17f || body.armInfluence[k/3]>.3f)continue
                left=min(left,abs(raw[k]));right=max(right,abs(raw[k]))
                front=max(front,raw[k+2]);back=min(back,raw[k+2])
            }
            if(right>0f) (left+right)*.5f to (front+back)*.5f else h*.09f to -h*.025f
        }
        for(i in p.indices step 3){
            val y=p[i+1]
            val t=ramp(.444f*h-y,0f,max(2f,.444f*h-end))
            if(t<=0f)continue
            val sign=if(p[i]<0f)-1f else 1f
            val row=(100*y/h).coerceIn(6f,46f)
            val j=row.toInt()
            val cx=centers[j].first+(row-j)*(centers[j+1].first-centers[j].first)
            val cz=centers[j].second+(row-j)*(centers[j+1].second-centers[j].second)
            val x=abs(p[i])-cx
            val z=p[i+2]-cz
            val a=atan2(x,z)
            val radius=opening/6.283f+.25f*cos(6*a)
            val gain=max(0f,radius-hypot(x,z))*min(1f,sqrt(t)*1.36f)
            p[i]=sign*max(.12f,abs(p[i])+gain*sin(a)+if(body.ab)max(0f,radius-cx+.3f)*t else 0f)
            p[i+2]+=gain*cos(a)
        }
        shape
    }
    return SomaPart(mesh,color,true,if(kind.skirt)"Companion skirt" else "Trousers",roughness=if(fabric==Fabric.SILK).58f else .94f,woven=fabric.woven)
 }
}
