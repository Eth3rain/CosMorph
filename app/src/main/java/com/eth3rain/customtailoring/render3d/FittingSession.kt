package com.eth3rain.customtailoring.render3d

import com.eth3rain.customtailoring.domain.*

internal enum class Look(val title:String,val category:GarmentCategory,val length:Float,val sleeve:Float,
                        val ease:Float,val collar:CollarType,val fabric:Fabric,val tone:Long){
    BEIGE("A款",GarmentCategory.JACKET,71f,55f,13f,CollarType.TURNDOWN,Fabric.WOOL,0xffe6ddcb),
    SHIRT("衬衫",GarmentCategory.SHIRT,60f,56f,7f,CollarType.TURNDOWN,Fabric.COTTON,0xffe7e3f8),
    TEE("T恤",GarmentCategory.BLOUSE,59f,21f,10f,CollarType.ROUND,Fabric.COTTON,0xff91b8b5),
    SUIT("西装",GarmentCategory.JACKET,69f,58f,12f,CollarType.VNECK,Fabric.WOOL,0xff334361),
    TUX("西装礼服",GarmentCategory.DRESS,106f,54f,7f,CollarType.VNECK,Fabric.WOOL,0xff24232e),
    GALA("礼服",GarmentCategory.DRESS,137f,0f,5f,CollarType.VNECK,Fabric.SILK,0xff943959)
}

internal data class FittingSession(
    val body:SomaSize=SomaSize(167f,84f,65f,93f,Sex.FEMALE,37f),
    val look:Look=Look.SHIRT,
    val length:Float=look.length,
    val sleeve:Float=look.sleeve,
    val ease:Float=look.ease,
    val color:Long=look.tone,
    val chest:Float?=null,val waist:Float?=null,val shoulder:Float?=null,
    val cuff:Float?=null,val neck:Float?=null,val hem:Float?=null,
    val fabric:Fabric=look.fabric,val lower:Lower=Lower()
){
    val dress get()=look.category==GarmentCategory.DRESS
    fun style()=SomaStyle(look.category,when{ sleeve==0f->SleeveType.SLEEVELESS;sleeve<=32f->SleeveType.SHORT;else->SleeveType.LONG },
        look.collar,length,sleeve,neck?:37f,hem?:if(look==Look.TUX)155f else if(look==Look.GALA)210f else maxOf(body.hip,body.chest)+ease+4f,
        ease,color,chest?:body.chest+ease,waist?:body.waist+ease+(if(look==Look.BEIGE)13f else 3f),shoulder?:body.shoulder+1.2f,
        cuff?:if(sleeve<=32f) body.chest*.31f+ease*.5f+4f else 23f,body.chest*.31f,body.height*.124f,fabric,lower.takeUnless{dress},look==Look.TUX,look==Look.BEIGE)

    fun edit(e:TryOnEdit):FittingSession{
        fun read(id:MeasureId,v:Float)=e.measurementsCm[id]?.toFloat()?:v
        fun row(key:String,v:Float?)=e.sizeSpec.firstOrNull{it.name==key}?.valueCm?.toFloat()?:v
        val d=e.design
        return copy(body=body.copy(height=read(MeasureId.HEIGHT,body.height),chest=read(MeasureId.CHEST,body.chest),
            waist=read(MeasureId.WAIST,body.waist),hip=read(MeasureId.HIP,body.hip),shoulder=read(MeasureId.SHOULDER,body.shoulder)),
            length=d?.lengthCm?.toFloat()?:length,sleeve=d?.sleeveLengthCm?.toFloat()?:sleeve,
            ease=d?.easeCm?.toFloat()?:ease,neck=d?.collarCm?.toFloat()?:neck,hem=d?.hemCm?.toFloat()?:hem,
            chest=row("胸围",chest),waist=row("中腰",waist),shoulder=row("肩宽",shoulder),cuff=row("袖口",cuff),
            color=e.colorArgb?:color,fabric=e.fabric?:fabric)
    }
    fun summary()=look.title+" · "+fabric.label+" · "+(if(sleeve==0f)"无袖" else "袖长 "+sleeve+" cm")+" · 衣长 "+length+" cm"+if(dress)"" else " · "+lower.kind.title+" "+lower.length+" cm"
    fun command(raw:String):FittingSession?{
        val s=raw.trim().replace(" ","").replace("Ｔ","T").replace("t恤","T恤")
        if(s.length>70 || listOf("不要","别换","怎么","为什么","吗","？","?","适合","建议","推荐").any{s.contains(it)})return null
        if(s in listOf("A款","换成A款","米色西装","米色西装短裙","换成米色西装短裙","A款米色西装短裙"))return beige(body)
        val pick=if("西装礼服" in s)Look.TUX else Look.entries.firstOrNull{s.contains(it.title)}?:if("连衣裙" in s)Look.GALA else null
        var f=if(pick!=null && pick!=look) FittingSession(body,pick,lower=lower) else this
        val shade=palette.entries.firstOrNull{it.key in s}?.value
        val fit=when{ "宽松" in s ->14f; "修身" in s->4f; "标准版" in s->8f;else->null }
        val cloth=mapOf("纯棉" to Fabric.COTTON,"亚麻" to Fabric.LINEN,"羊毛" to Fabric.WOOL,"真丝" to Fabric.SILK).entries.firstOrNull{it.key in s}?.value
        val item=Bottom.entries.firstOrNull{it.title in s}
        if(item!=null || listOf("下装","裤","脚口","裙摆").any{it in s} || ("裙长" in s && !f.dress)){
            require(!f.dress){"礼服为连身款，先换上装再选下装"}
            var b=if(item==null||item==lower.kind)lower else Lower(item,color=lower.color,fabric=lower.fabric)
            require(!("裤" in s && b.kind.skirt || "裙" in s && !b.kind.skirt)){"请先选择对应的裤装或裙装"}
            val edits=Regex("""(裤长|裙长|脚口|裙摆|松量)(改成|改为|设为|调到|缩短|剪短|加长|延长|增加|减少|短|长)?(\d{1,3}(?:\.\d+)?)(厘米|公分|cm)?""").findAll(s).toList()
            if(item==null && edits.isEmpty() && shade==null && cloth==null && fit==null)return null
            b=b.copy(color=shade?:b.color,fabric=cloth?:b.fabric,ease=fit?:b.ease)
            for(m in edits){
                val (key,op,n)=m.destructured
                fun v(old:Float)=when(op){"短","剪短","缩短","减少"->old-n.toFloat();"长","加长","增加","延长"->old+n.toFloat();else->n.toFloat()}
                b=when(key){"松量"->b.copy(ease=v(b.ease));"脚口","裙摆"->b.copy(opening=v(b.opening));else->b.copy(length=v(b.length))}
            }
            return f.copy(lower=b)
        }
        val change=Regex("""(袖子|袖长|衣长|裙长|松量)(改成|改为|设为|调到|缩短|剪短|加长|延长|增加|减少|短|长)?(\d{1,3}(?:\.\d+)?)(厘米|公分|cm)?""").findAll(s).toList()
        if(change.isEmpty() && listOf("袖长","袖子","衣长","裙长","松量").any{s.contains(it)})return null
        if(pick==null && change.isEmpty() && fit==null && shade==null && cloth==null)return null
        if(pick==null && change.isEmpty() && !listOf("换","改","试","穿","宽松","修身","标准版").any{s.contains(it)} && s !in palette.keys)return null
        f=f.copy(color=shade?:f.color,ease=fit?:f.ease,fabric=cloth?:f.fabric,
            chest=if(fit!=null)null else f.chest,waist=if(fit!=null)null else f.waist)
        for(m in change){
            val (field,op,num)=m.destructured
            fun value(v:Float)=when(op){"剪短","缩短","短","减少"->v-num.toFloat();"增加","加长","延长","长"->v+num.toFloat();else->num.toFloat()}
            f=when(field){
                "袖长","袖子"-> f.copy(sleeve=value(f.sleeve).also{require(it in 4f..85f){"袖长范围 4–85 cm，无袖款请指定袖长"}})
                "松量"-> f.copy(ease=value(f.ease).also{require(it in 0f..40f){"松量范围 0–40 cm"}},chest=null,waist=null)
                else-> f.copy(length=value(f.length).also{require(it in 20f..170f){"衣长范围 20–170 cm"}})
            }
        }
        return f
    }
    companion object{
        fun beige(body:SomaSize)=FittingSession(body,Look.BEIGE,lower=Lower(Bottom.A_LINE,45f,3f,116f,Look.BEIGE.tone,Fabric.WOOL))
        val palette=linkedMapOf("藏蓝色" to 0xff243855L,"酒红色" to 0xff8c3044L,"黑色" to 0xff242431L,
            "白色" to 0xfff6f3ecL,"蓝色" to 0xff4a7bafL,"红色" to 0xffbf3445L,"粉色" to 0xffe7a4b6L,
            "紫色" to 0xff8a6badL,"绿色" to 0xff468479L)
    }
}
