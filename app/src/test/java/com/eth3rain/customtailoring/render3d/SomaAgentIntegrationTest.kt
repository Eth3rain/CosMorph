package com.eth3rain.customtailoring.render3d

import com.eth3rain.customtailoring.domain.Anthropometry
import com.eth3rain.customtailoring.domain.CollarType
import com.eth3rain.customtailoring.domain.Fabric
import com.eth3rain.customtailoring.domain.FlowBlock
import com.eth3rain.customtailoring.domain.FlowEvent
import com.eth3rain.customtailoring.domain.FlowMessage
import com.eth3rain.customtailoring.domain.FlowPattern
import com.eth3rain.customtailoring.domain.FlowProfile
import com.eth3rain.customtailoring.domain.FlowRequest
import com.eth3rain.customtailoring.domain.FlowRole
import com.eth3rain.customtailoring.domain.FlowRules
import com.eth3rain.customtailoring.domain.FlowStage
import com.eth3rain.customtailoring.domain.FlowState
import com.eth3rain.customtailoring.domain.GarmentCategory
import com.eth3rain.customtailoring.domain.GarmentDesign
import com.eth3rain.customtailoring.domain.MeasureId
import com.eth3rain.customtailoring.domain.PatternSource
import com.eth3rain.customtailoring.domain.PatternSpec
import com.eth3rain.customtailoring.domain.Sex
import com.eth3rain.customtailoring.domain.SizeSpecItem
import com.eth3rain.customtailoring.domain.SleeveType
import com.eth3rain.customtailoring.engine.GarmentMeasures
import com.eth3rain.customtailoring.flow.DemoFlow
import com.eth3rain.customtailoring.flow.FlowBlockParser
import com.eth3rain.customtailoring.flow.OpenAiTailoringGateway
import com.eth3rain.customtailoring.render.PatternDrafts
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.InetSocketAddress
import java.util.concurrent.LinkedBlockingQueue
import kotlin.math.sqrt

class SomaAgentIntegrationTest {
    private val json = Json { ignoreUnknownKeys = true }
    private val template = SomaTemplate.decode(File("src/main/assets/${SomaTemplate.ASSET}").readBytes())
    private val initial = FlowState(
        stage = FlowStage.TRYON,
        profile = FlowProfile(sex = Sex.FEMALE, heightCm = 165.0, weightKg = 54.0, confirmed = true),
        measurements = Anthropometry.referenceSet(165.0, 54.0, Sex.FEMALE)
            .set(MeasureId.CHEST, 86.0).set(MeasureId.WAIST, 68.0).set(MeasureId.HIP, 92.0).set(MeasureId.SHOULDER, 36.5),
        pattern = FlowPattern(
            spec = PatternSpec(source = PatternSource.REFERENCE, referencePhotoPaths = listOf("sample-reference-local.jpg")),
            design = GarmentDesign(lengthCm = 63.0, sleeveLengthCm = 55.0),
            sizeSpec = listOf(SizeSpecItem("袖长", 55.0)),
            notes = listOf("示例衬衫"),
        ),
    )

    @Test fun physicsRespondsToWindGravityAndFabric() {
        val body=fit(initial)
        fun solve(wind: Float,gravity: Float,fabric: Fabric): ClothRun {
            val run=ClothRun(true,wind,gravity)
            val outfit=SomaShirt.fit(body,style(initial).copy(fabric=fabric),run=run)
            assertTrue(outfit.pieces.all { it.points.all(Float::isFinite) })
            assertEquals(25,run.frames.size)
            return run
        }
        val calm=solve(0f,981f,Fabric.COTTON)
        val zero=solve(0f,0f,Fabric.COTTON)
        val windy=solve(700f,981f,Fabric.COTTON)
        val silk=solve(700f,981f,Fabric.SILK)
        fun mean(f: FloatArray,axis: Int)=(0 until SomaShirt.ACROSS).map { f[3*it+axis] }.average()*100
        val drop=mean(zero.frames.last(),1)-mean(calm.frames.last(),1)
        val shift=mean(windy.frames[10],0)-mean(calm.frames[10],0)
        val silkShift=mean(silk.frames[10],0)-mean(windy.frames[10],0)
        println("XPBD dropCm=$drop driftCm=$shift silkDifference=$silkShift contacts=${calm.contacts}")
        assertTrue(drop>0.005 && drop<3)
        assertTrue(shift>.25 && kotlin.math.abs(silkShift)>.01)
        assertTrue(calm.contacts>0)
        for (frame in windy.frames) {
            for (k in 38*81*3 until 39*81*3) assertEquals(windy.frames.first()[k],frame[k],.00001f)
        }
    }

    @Test fun configuredEditorFeedsSolver() = runBlocking {
        val requests=LinkedBlockingQueue<String>()
        val server=HttpServer.create(InetSocketAddress("127.0.0.1",0),0)
        server.createContext("/v1/chat/completions") { e ->
            requests.add(e.requestHeaders.getFirst("Authorization").orEmpty()+" "+e.requestBody.bufferedReader().readText())
            e.responseHeaders.add("Content-Type","text/event-stream")
            e.sendResponseHeaders(200,0)
            e.responseBody.bufferedWriter().use { out ->
                val message="""已建议调整。
```flow
{"stage":"DONE","edit":{"fabric":"SILK","design":{"sleeveLengthCm":53}}}
```"""
                for (chunk in message.chunked(5)) out.write("data: {\"choices\":[{\"delta\":{\"content\":${JsonPrimitive(chunk)}}}]}\n\n")
                out.write("data: [DONE]\n\n")
            }
        }
        server.start()
        val client=OkHttpClient()
        try {
            val config=com.eth3rain.customtailoring.data.local.AppSettings(agentBaseUrl="http://127.0.0.1:${server.address.port}/v1",
                agentModel="local-fixture",agentApiKey="local-test-only",useTryOnAgent=true)
            val gateway=OpenAiTailoringGateway(client,json,config){config.agentBaseUrl}
            val req=FlowRequest(initial,listOf("never-upload.jpg"),listOf(FlowMessage(0,FlowRole.USER,"private-history")),
                FlowMessage(1,FlowRole.USER,"袖子剪短两厘米，换真丝"))
            val events=withTimeout(8000) { gateway.chat(req).toList() }
            val next=FlowRules.apply(initial,events.filterIsInstance<FlowEvent.Block>().single().block)
            val raw=requests.remove()
            assertTrue(raw.startsWith("Bearer local-test-only ") && raw.contains("local-fixture") && raw.contains("55.0"))
            assertFalse(raw.contains("private-history") || raw.contains(".jpg") || raw.contains("image_url"))
            assertEquals(FlowStage.TRYON,next.stage)
            assertEquals(53f,style(next).sleeveLength,.001f)
            assertEquals(Fabric.SILK,style(next).fabric)
            val run=ClothRun(true)
            val body=fit(next)
            val glb=somaGlb(somaParts(body,style(next),body.surface.normals(),run))
            assertEquals(25,run.frames.size)
            assertEquals("glTF",String(glb,0,4))
        } finally {
            server.stop(0)
            client.dispatcher.executorService.shutdown()
            client.connectionPool.evictAll()
        }
    }

    @Test fun blouseSideSeamsClose() {
        val cut = style(initial)
        val cols = SomaShirt.ACROSS
        for (hip in listOf(88f, 95f, 104f)) {
            val body = template.fit(SomaSize(165f,86f,73.2f,hip,Sex.FEMALE,36.5f))
            val layers = SomaClothes.fit(body,null,body.surface.normals()).pieces
            val shirt = SomaShirt.fit(body,cut.copy(hemGirth = hip+13f, waistGirth = 81.4f),layers)
            val (front,back) = shirt.pieces
            for (row in 0..SomaShirt.LOWER) for (col in listOf(0,cols-1)) for (axis in 0..2) {
                val a = 3*(row*cols+col)+axis
                val b = 3*(row*cols+cols-1-col)+axis
                assertEquals("side seam at hip=$hip row=$row",front.points[a],back.points[b],.001f)
            }
        }
    }

    @Test fun customFitThenAgent() {
        val state = FlowRules.apply(initial, FlowBlock(edit = com.eth3rain.customtailoring.domain.TryOnEdit(
            measurementsCm = mapOf(MeasureId.HEIGHT to 168.4, MeasureId.CHEST to 89.0,
                MeasureId.WAIST to 71.5, MeasureId.HIP to 95.0, MeasureId.SHOULDER to 38.5),
            sizeSpec = listOf(SizeSpecItem("胸围",101.0),SizeSpecItem("中腰",82.5)),
            design = GarmentDesign(lengthCm=61.5,sleeveLengthCm=52.5))))
        val next = FlowRules.apply(state, FlowBlock(edit = com.eth3rain.customtailoring.domain.TryOnEdit(
            design = GarmentDesign(sleeveLengthCm=50.5))))
        assertEquals(state.measurements, next.measurements)
        val fitted = template.fit(SomaSize.from(next.measurements!!, Sex.FEMALE))
        listOf(89f,71.5f,95f).forEachIndexed { i, target -> assertEquals(target,fitted.measurements[i],.6f) }
        val cut = style(next)
        assertEquals(101f,cut.chestGirth!!,.01f)
        assertEquals(82.5f,cut.waistGirth!!,.01f)
        assertEquals(50.5f,cut.sleeveLength,.01f)
        assertTrue(somaParts(fitted,cut,fitted.surface.normals()).all { part -> part.mesh.points.all { it.isFinite() } })
    }

    @Test
    fun usesExistingDimensionsAcrossSsePatternsAndShirtGeometry() = runBlocking {
        val requests = LinkedBlockingQueue<String>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/chat/completions") { exchange ->
            val request = exchange.requestBody.bufferedReader(Charsets.UTF_8).use { it.readText() }
            requests.add(request)
            val user = json.parseToJsonElement(request).jsonObject.getValue("messages").jsonArray.last().jsonObject
            val utterance = user.getValue("content").jsonArray.first().jsonObject.getValue("text").jsonPrimitive.content
            val response = when {
                "袖子剪短" in utterance -> """{"edit":{"design":{"sleeveLengthCm":53}}}"""
                "成衣胸围" in utterance ->
                    """{"edit":{"sizeSpec":[{"name":"胸围","valueCm":108},{"name":"肩宽","valueCm":42.5},{"name":"袖口","valueCm":30}]}}"""
                "立领" in utterance ->
                    """{"edit":{"design":{"sleeveType":"SHORT","sleeveLengthCm":24,"collarType":"STAND","collarCm":38,"lengthCm":60,"hemCm":110,"easeCm":12},"fabric":"LINEN","colorArgb":4283660387}}"""
                else -> """{"edit":{"measurementsCm":{"WAIST":72}}}"""
            }
            exchange.responseHeaders.set("Content-Type", "text/event-stream; charset=utf-8")
            exchange.sendResponseHeaders(200, 0)
            exchange.responseBody.bufferedWriter(Charsets.UTF_8).use { writer ->
                for (delta in listOf("已调整。\n", "``", "`flow\n", response, "\n```")) {
                    val content = json.encodeToString(JsonPrimitive.serializer(), JsonPrimitive(delta))
                    writer.append("data: {\"choices\":[{\"delta\":{\"content\":$content}}]}\n\n")
                    writer.flush()
                }
                writer.append("data: [DONE]\n\n")
                writer.flush()
            }
        }
        server.start()
        val client = OkHttpClient()
        try {
            val gateway = OpenAiTailoringGateway(client, json) { "http://127.0.0.1:${server.address.port}" }
            suspend fun ask(state: FlowState, text: String): FlowState {
                val flow = gateway.chat(FlowRequest(state, emptyList(), emptyList(), FlowMessage(1, FlowRole.USER, text)))
                val events = withTimeout(8_000) { flow.toList() }
                assertEquals(1, events.count { it == FlowEvent.Done })
                assertFalse(events.filterIsInstance<FlowEvent.Token>().joinToString("") { it.text }.contains("flow"))
                val payload = json.parseToJsonElement(requests.remove()).jsonObject
                val system = payload.getValue("messages").jsonArray.first().jsonObject.getValue("content") as JsonPrimitive
                assertTrue(system.isString && system.content.contains("edit.measurementsCm"))
                assertFalse(system.content.contains("sample-reference-local.jpg"))
                return FlowRules.apply(state, events.filterIsInstance<FlowEvent.Block>().single().block)
            }

            val beforeBody = fit(initial)
            val beforeStyle = style(initial)
            val afterSleeve = ask(initial, "袖子剪短 2 厘米")
            val afterBody = fit(afterSleeve)
            val shorter = style(afterSleeve)
            val endsBefore = sleeveEnds(beforeBody, beforeStyle)
            val endsAfter = sleeveEnds(afterBody, shorter)
            assertEquals(55.0, beforeStyle.sleeveLength.toDouble(), .01)
            assertEquals(53.0, shorter.sleeveLength.toDouble(), .01)
            assertTrue(beforeBody.surface.points.contentEquals(afterBody.surface.points))
            endsBefore.zip(endsAfter).forEach { (before, after) ->
                assertEquals(2.0, (before - after).toDouble(), .09)
            }
            assertEquals(initial.pattern?.spec, afterSleeve.pattern?.spec)
            assertEquals(initial.pattern?.notes, afterSleeve.pattern?.notes)
            assertEquals(53.0, afterSleeve.pattern!!.sizeSpec.first { it.name == "袖长" }.valueCm, .001)

            val afterWaist = ask(afterSleeve, "净体腰围改成 72 厘米")
            val fittedWaist = fit(afterWaist)
            assertEquals(afterSleeve.pattern, afterWaist.pattern)
            assertEquals(72.0, fittedWaist.measurements[1].toDouble(), .6)
            assertEquals(4.0, (fittedWaist.measurements[1] - afterBody.measurements[1]).toDouble(), .65)
            assertEquals(afterSleeve.measurements!![MeasureId.CHEST], afterWaist.measurements!![MeasureId.CHEST])
            assertEquals(FlowStage.TRYON, afterWaist.stage)
            sleeveEnds(fittedWaist, style(afterWaist))
            println("mesh cuff ends $endsBefore -> $endsAfter cm; mesh waist ${afterBody.measurements[1]} -> ${fittedWaist.measurements[1]} cm")
            exportFigure("initial", beforeBody, beforeStyle)
            exportFigure("shorter", afterBody, shorter)
            exportFigure("waist", fittedWaist, style(afterWaist))

            val roomy = ask(initial, "成衣胸围改成 108，肩宽 42.5，袖口 30")
            val roomyStyle = style(roomy)
            val roomyBody = fit(roomy)
            assertTrue(beforeBody.surface.points.contentEquals(roomyBody.surface.points))
            assertEquals(108f, roomyStyle.chestGirth!!, .001f)
            assertEquals(42.5f, roomyStyle.shoulderWidth!!, .001f)
            assertEquals(30f, roomyStyle.cuffGirth!!, .001f)
            val plainShirt = SomaShirt.fit(beforeBody, beforeStyle)
            val roomyShirt = SomaShirt.fit(roomyBody, roomyStyle)
            assertChestClearance(beforeBody, plainShirt)
            assertEquals(21.25f, roomyShirt.pieces.first().points.let { it[it.size - 3] }, .02f)
            assertTrue(roomyShirt.pieces.first().points.zip(plainShirt.pieces.first().points).any { (next, old) ->
                next > old + 1f
            })
            val roomyDraft = PatternDrafts.build(roomy.pattern!!, roomy.measurements!!, Sex.FEMALE)
            assertTrue(roomyDraft.pieces.any { it.note == "肩宽 42.5" })
            exportFigure("roomy", roomyBody, roomyStyle)

            val summer = ask(initial, "换短袖立领，袖长 24，领围 38，衣长 60，下摆 110，松量 12，亚麻")
            val summerStyle = style(summer)
            val summerFit = SomaShirt.fit(beforeBody, summerStyle)
            assertChestClearance(beforeBody, summerFit)
            assertEquals(SleeveType.SHORT, summerStyle.sleeve)
            assertEquals(CollarType.STAND, summerStyle.collar)
            assertEquals(Fabric.LINEN, summerStyle.fabric)
            assertEquals(38f, summerStyle.collarGirth!!, .001f)
            assertEquals(110f, summerStyle.hemGirth!!, .001f)
            assertEquals(3f, summerFit.hemY - plainShirt.hemY, .02f)
            assertTrue(summerFit.details.none { it.name == "Collar leaf" })
            assertEquals(24f, sleeveEnds(beforeBody, summerStyle).first(), .15f)
            val summerDraft = PatternDrafts.build(summer.pattern!!, summer.measurements!!, Sex.FEMALE)
            assertTrue(summerDraft.pieces.any { it.note == "袖长 24" })
            assertTrue(summerDraft.pieces.any { it.note == "领围 38" })
            val table = GarmentMeasures(summer.pattern, summer.measurements, Sex.FEMALE).rows().associate { it.name to it.valueCm }
            assertEquals(60.0, table.getValue("衣长"), .001)
            assertEquals(24.0, table.getValue("袖长"), .001)
            assertEquals(110.0, table.getValue("下摆"), .001)
            exportFigure("summer", beforeBody, summerStyle)

            val widerMeasures = Anthropometry.referenceSet(174.0, 70.0, Sex.FEMALE)
                .set(MeasureId.CHEST, 98.0).set(MeasureId.WAIST, 80.0).set(MeasureId.HIP, 104.0).set(MeasureId.SHOULDER, 41.0)
            val taller = initial.copy(
                profile = initial.profile.copy(heightCm = 174.0, weightKg = 70.0),
                measurements = widerMeasures,
                pattern = DemoFlow.demoPattern(widerMeasures, Sex.FEMALE).copy(design = GarmentDesign(sleeveLengthCm = 60.0)),
            )
            val tallBody = fit(taller)
            val tallStyle = style(taller)
            assertEquals(98f, tallBody.measurements[0], .8f)
            assertEquals(80f, tallBody.measurements[1], .8f)
            assertEquals(104f, tallBody.measurements[2], .8f)
            assertEquals(106f, tallStyle.chestGirth!!, .01f)
            sleeveEnds(tallBody, tallStyle)
            assertChestClearance(tallBody, SomaShirt.fit(tallBody, tallStyle))
            exportFigure("taller", tallBody, tallStyle)
        } finally {
            server.stop(0)
            client.connectionPool.evictAll()
            client.dispatcher.executorService.shutdown()
        }
    }

    @Test
    fun rejectsInvalidOrOutOfStageEditsAndSupportsDemoAndAllGarmentCategories() {
        val invalid = FlowBlockParser.parse(
            "```flow\n{\"edit\":{\"design\":{\"sleeveLengthCm\":999},\"measurementsCm\":{\"WAIST\":-1}}}\n```",
        ).block!!
        assertEquals(initial, FlowRules.apply(initial, invalid))
        val demo = DemoFlow.reply(initial, "净体腰围改成 72 厘米")
        val demoState = FlowRules.apply(initial, demo.block!!)
        assertEquals(72.0, demoState.measurements!![MeasureId.WAIST]!!, .001)
        val fitEdit = DemoFlow.reply(initial, "成衣胸围改成 108，袖口改成 29，换亚麻")
        val fitState = FlowRules.apply(initial, fitEdit.block!!)
        assertEquals(initial.measurements, fitState.measurements)
        assertEquals(108f, style(fitState).chestGirth!!, .001f)
        assertEquals(29f, style(fitState).cuffGirth!!, .001f)
        assertEquals(Fabric.LINEN, style(fitState).fabric)
        val done = initial.copy(stage = FlowStage.DONE)
        assertEquals(done, FlowRules.apply(done, demo.block))
        val body = fit(initial)
        val normals = body.surface.normals()
        for (category in GarmentCategory.entries) {
            val pattern = FlowPattern(spec = PatternSpec(category = category))
            val garment = SomaStyle.from(GarmentMeasures(pattern, initial.measurements!!, Sex.FEMALE))
            val outfit = SomaClothes.fit(body, garment, normals)
            assertTrue(category.name, outfit.pieces.all { it.points.all(Float::isFinite) && it.triangles.isNotEmpty() })
            if (category == GarmentCategory.SHIRT) {
                for (name in listOf("Cuff", "Collar leaf", "Placket", "Buttons", "Chest pocket")) {
                    assertTrue(name, outfit.details.any { it.name == name && it.mesh.triangles.isNotEmpty() })
                }
                assertEquals(2, outfit.details.count { it.name == "Cuff" })
                assertTrue(outfit.details.all { it.mesh.points.all(Float::isFinite) })
            }
        }
    }

    private fun fit(state: FlowState) = template.fit(SomaSize.from(state.measurements!!, state.profile.sex))
    private fun style(state: FlowState) = SomaStyle.from(GarmentMeasures(state.pattern!!, state.measurements!!, state.profile.sex))

    private fun assertChestClearance(body: FittedSoma, outfit: SomaOutfit) {
        val skin = SurfaceDepth(listOf(body.surface))
        val shirt = SurfaceDepth(outfit.pieces)
        val h = body.size.height
        for (x in listOf(-h * .035f, 0f, h * .035f)) {
            for (level in listOf(.694f, .719f, .737f)) {
                val y = h * level
                val gap = shirt.at(x, y, 1f) - skin.at(x, y, 1f)
                assertTrue("Chest panel has a natural gap at x=$x y=$y: $gap cm", gap in .18f..4.9f)
            }
        }
    }

    private fun sleeveEnds(body: FittedSoma, style: SomaStyle): List<Float> {
        val cuffs = SomaClothes.fit(body, style, body.surface.normals()).details.filter { it.name == "Cuff" }
        assertEquals(2, cuffs.size)
        return body.arms.zip(cuffs).map { (arm, cuff) ->
            val s = arm.first()
            val dx = arm.last().x - s.x
            val dy = arm.last().y - s.y
            val dz = arm.last().z - s.z
            val norm = sqrt(dx * dx + dy * dy + dz * dz)
            val points = cuff.mesh.points
            val center = FloatArray(3) { axis -> (axis until points.size step 3).map { points[it] }.average().toFloat() }
            (points.indices step 3).maxOf {
                val x = points[it] - s.x
                val y = points[it + 1] - s.y
                val z = points[it + 2] - s.z
                val reach = (x * dx + y * dy + z * dz) / norm
                val radius2 = (0..2).sumOf { axis ->
                    val offset = (points[it + axis] - center[axis]).toDouble()
                    offset * offset
                }
                assertTrue("A cuff must stay around its own arm", radius2 < 90.0 && points[it] * s.x > 0f)
                reach
            }
        }
    }

    private fun exportFigure(label: String, body: FittedSoma, style: SomaStyle) {
        val dir = System.getenv("SOMA_AGENT_QA_DIR")?.let { File(it).apply { mkdirs() } } ?: return
        File(dir, "$label.glb").writeBytes(somaGlb(somaParts(body, style, body.surface.normals())))
    }
}
