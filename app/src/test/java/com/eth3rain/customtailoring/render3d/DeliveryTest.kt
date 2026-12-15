package com.eth3rain.customtailoring.render3d
import com.eth3rain.customtailoring.agent.AgentActionParser
import com.eth3rain.customtailoring.domain.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class DeliveryTest {
    @org.junit.Test fun beigeEdits(){
        val a=FittingSession().command("A款")!!
        assertEquals(Look.BEIGE,a.look)
        assertEquals(a.color,a.lower.color)
        val b=a.command("袖子缩短2厘米")!!.command("裙长改为48厘米")!!
        assertEquals(53f,b.sleeve);assertEquals(48f,b.lower.length)
        assertEquals(a.body,b.body);assertEquals(Bottom.WIDE,b.command("换成黑色阔腿裤")!!.lower.kind)
    }
 @Test fun localAndAgent(){
    val a=FittingSession()
    val raw="\u0060\u0060\u0060actions\n"+"""[{"type":"TRY_ON","target":"换成藏蓝色西装","label":"试穿"}]"""+"\n\u0060\u0060\u0060"
    val act=AgentActionParser.parse(raw).actions.single()
    assertEquals(ActionType.TRY_ON,act.type)
    val b=a.command(act.target)!!
    assertEquals(Look.TUX,b.command("换成西装礼服")!!.look);assertEquals(Look.SUIT,b.look);assertEquals(0xff243855L,b.color)
    assertEquals(56f,b.command("袖子缩短2厘米")!!.sleeve)
    assertEquals(61.5f,b.command("袖长改为61.5厘米")!!.sleeve)
    assertNull(a.command("怎么搭配西装？"))
    assertTrue(runCatching { a.command("袖长增加100厘米") }.isFailure)
    val c=b.edit(TryOnEdit(measurementsCm=mapOf(MeasureId.HEIGHT to 163.0,MeasureId.CHEST to 84.0)))
    assertEquals(163f,c.command("礼服")!!.body.height)
    assertEquals(84f,c.command("T恤")!!.body.chest)
 }
 @Test fun separates(){
    val f=FittingSession().command("换成黑色阔腿裤")!!
    assertEquals(56f,f.sleeve)
    assertEquals(91f,f.command("裤长缩短3厘米")!!.lower.length)
    assertEquals(f.lower,f.command("礼服")!!.command("T恤")!!.lower)
    assertEquals(66f,f.command("百褶裙")!!.command("裙长改为66厘米")!!.lower.length)
    assertTrue(runCatching{f.command("裤长增加100厘米")}.isFailure)
    val body=SomaTemplate.decode(File("src/main/assets/soma-body.bin").readBytes()).fit(f.body)
    for(kind in Bottom.entries){
       val part=Lower(kind).part(body,f.style().copy(lower=Lower(kind)),body.surface.normals(),85f)
       assertTrue(part.mesh.points.all{it.isFinite()} && part.mesh.triangles.isNotEmpty())
    }
 }
 @Test fun ab(){
    val ab=ABTemplate(File("src/main/assets/ab-body.bin").readBytes())
    for(h in listOf(160f,167f,174f)){
      val f=FittingSession().copy(body=FittingSession().body.copy(height=h))
      val body=ab.fit(f.body)
      assertArrayEquals(floatArrayOf(84f,65f,93f),body.measurements,.25f)
      val cloth=ClothRun(true)
      val parts=somaParts(body,f.style(),body.surface.normals(),cloth)
      assertTrue(parts.all{part->part.mesh.points.all{it.isFinite()}})
      assertTrue(cloth.frames.size>1)
      assertFalse(cloth.frames.first().contentEquals(cloth.frames.last()))
    }
 }
 @Test fun gallery(){
    val tpl=SomaTemplate.decode(File("src/main/assets/soma-body.bin").readBytes())
    val dest=File("build/wardrobe").apply{mkdirs()}
    for(h in listOf(171f,160f)){
      val body=tpl.fit(SomaSize(h,if(h==171f)87f else 84f,66f,if(h==171f)94f else 90f,Sex.FEMALE,38f))
      for(l in Look.entries){
        val s=FittingSession(body.size,l)
        val parts=somaParts(body,s.style(),body.surface.normals())
        assertTrue(parts.all{m->m.mesh.points.all{it.isFinite()} && m.mesh.triangles.all{it in 0 until m.mesh.points.size/3}})
        assertTrue(parts.any{it.name=="Fitted body"})
        if(l==Look.SUIT){
            val hem=parts.first{it.name=="Garment"}.mesh.points
            assertTrue(hem[80*3]-hem[0]>body.size.hip*.39f)
        }
        val names=parts.map{it.name}
        if(l==Look.SHIRT||l==Look.SUIT){
            val top=parts.first{it.name=="Companion skirt"}.mesh.points[1]
            for(short in parts.filter{it.name=="Base shorts"}){
                assertTrue(short.mesh.triangles.toList().chunked(3).none{tri->tri.all{short.mesh.points[it*3+1]<top-.4f}})
            }
        }
        when(l){
          Look.BEIGE -> {assertEquals(6,names.count{it=="Horn button"});assertEquals(2,names.count{it=="Patch pocket"})}
          Look.TEE -> assertTrue("Placket" !in names && "Buttons" !in names)
          Look.SUIT -> assertEquals(2,names.count{it=="Notched lapel"})
          Look.TUX -> assertEquals(6,names.count{it=="Gilt button"})
          Look.GALA -> assertTrue("Satin sash" in names)
          Look.SHIRT -> assertTrue("Buttons" in names)
        }
        File(dest,l.name+h.toInt()+".glb").writeBytes(somaGlb(parts))
      }
    }
 }
}
