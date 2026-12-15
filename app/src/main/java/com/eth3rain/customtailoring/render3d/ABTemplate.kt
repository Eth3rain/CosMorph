package com.eth3rain.customtailoring.render3d
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*

/** AB07 full topology. Centimetres. Neck terminates inside the Mint head. */
internal class ABTemplate(data:ByteArray){
 private val b=ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
 init{require(b.int==0x38304241)}
 private val n=b.int
 private val count=b.int
 init{require(n in 1..60000 && count in 3..500000 && count%3==0 && b.remaining()==(n+6)*12+n+2*count)}
 private val rest=FloatArray((n+6)*3){b.float}
 private val arm=FloatArray(n){(b.get().toInt() and 255)/255f}
 private val tri=IntArray(count){b.short.toInt() and 65535}
 private val levels=floatArrayOf(122f,107f,86f)
 private val rings=levels.map{y->
  val a=IntArray(count);var len=0
  for(k in tri.indices step 3){
   val i=tri[k];val j=tri[k+1];val l=tri[k+2]
   if(arm[i]+arm[j]+arm[l]>1.02f)continue
   val x1=rest[3*i+1];val x2=rest[3*j+1];val x3=rest[3*l+1]
   if(y in minOf(x1,x2,x3)-.01f..maxOf(x1,x2,x3)+.01f){a[len++]=i;a[len++]=j;a[len++]=l}
  }
  a.copyOf(len)
 }
 fun fit(size:SomaSize):FittedSoma{
  val scale=size.height/167f
  val target=floatArrayOf(size.chest,size.waist,size.hip)
  val body=FloatArray(rest.size)
  val measured=FloatArray(3)
  val ratios=FloatArray(3){1f}
  val offset=(size.shoulder/scale-37f).coerceIn(-8f,12f)*.5f
  val abduction=max(2.4f,(size.hip/scale-93f)*.20f+2.6f)-offset
  for(pass in 0..3){
   for(i in 0 until n+6){
    val k=i*3;val x=rest[k];val y=rest[k+1];val z=rest[k+2]
    val limb=if(i>=n)1f else ramp(arm[i],.1f,.72f)
    val factor=when{
     y<86 -> (ratios[2]-1)*ramp(y,55f,86f)
     y<107 -> ratios[2]-1+(ratios[1]-ratios[2])*ramp(y,86f,107f)
     y<122 -> ratios[1]-1+(ratios[0]-ratios[1])*ramp(y,107f,122f)
     else -> (ratios[0]-1)*(1-ramp(y,122f,135f))
    }*(1-limb)
    val shift=offset*max(limb,ramp(y,121f,134f)*(1-ramp(y,135f,142f))*ramp(abs(x),5f,16f))+
        limb*abduction*(1-ramp(y,86f,131f))
    body[k]=(x*(1+factor)+sign(x)*shift)*scale
    body[k+1]=y*scale
    body[k+2]=(z+(z-3f)*factor-1.0f*ramp(z,8f,13f)*ramp(y,116f,121f)*(1-ramp(y,123f,127f))-3.6f*ramp(y,48f,85f)*(1-ramp(y,108f,137f)))*scale
   }
   for(i in levels.indices){
    measured[i]=sectionLength(body,rings[i],levels[i]*scale)
    ratios[i]=(ratios[i]*target[i]/measured[i].coerceAtLeast(1f)).coerceIn(.7f,1.45f)
   }
   if(measured.indices.all{abs(measured[it]-target[it])<.1f})break
  }
  val joints=List(2){side->List(3){index->val j=3*(n+3*side+index);Vec3(body[j],body[j+1],body[j+2])}}
  return FittedSoma(size,SurfaceMesh(body.copyOf(3*n),tri),joints,arm,measured,true)
 }
}
