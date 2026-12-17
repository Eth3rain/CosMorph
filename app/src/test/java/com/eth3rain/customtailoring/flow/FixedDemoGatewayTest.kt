package com.eth3rain.customtailoring.flow

import com.eth3rain.customtailoring.data.local.BackendSampleStore
import com.eth3rain.customtailoring.di.AppJson
import com.eth3rain.customtailoring.domain.FlowBlock
import com.eth3rain.customtailoring.domain.FlowEvent
import com.eth3rain.customtailoring.domain.FlowMessage
import com.eth3rain.customtailoring.domain.FlowRequest
import com.eth3rain.customtailoring.domain.FlowRole
import com.eth3rain.customtailoring.domain.FlowRules
import com.eth3rain.customtailoring.domain.FlowStage
import com.eth3rain.customtailoring.domain.FlowState
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class FixedDemoGatewayTest {
    private var loads = 0
    private val gateway = FixedDemoGateway {
        loads++
        fun sample(name: String) = File("src/main/assets/backend/$name").readText()
        FixedDemo(
            HumanetMeasurement.decode(sample("humanet-measurements.json")),
            BackendSampleStore.parse(sample("sample.json")),
            AppJson.decodeFromString(sample("soma-fixed-suit.json")),
        )
    }

    private var state = FlowState()

    private suspend fun send(text: String): Pair<String, FlowBlock> {
        val user = FlowMessage(1L, FlowRole.USER, text)
        val events = gateway.chat(FlowRequest(state, emptyList(), emptyList(), user)).toList()
        assertSame(FlowEvent.Done, events.last())
        assertTrue(events.size > 3)
        val reply = events.dropLast(2).joinToString("") { (it as FlowEvent.Token).text }
        val block = (events[events.size - 2] as FlowEvent.Block).block
        state = FlowRules.apply(state, block)
        block.stage?.let {
            assertTrue(FixedDemoGateway.advances(state.stage, text))
            assertTrue(FlowRules.check(state.stage, it, state, "下一步") is FlowRules.Advance.Allowed)
            state = state.copy(stage = it)
        }
        return reply to block
    }

    @Test
    fun quickRepliesStreamThenAttachCardsWithOneBody() = runTest {
        val start = send(FixedDemoGateway.OPENING).second
        assertTrue(state.profile.complete)
        assertFalse(state.profile.confirmed)
        val measured = send(start.suggestions.first()).second
        assertTrue(state.profile.confirmed)
        assertEquals(FlowStage.MEASURE, state.stage)
        assertSame(gateway.demo!!.measurement.body, measured.measurements)
        val drafted = send(measured.suggestions.first()).second
        assertEquals(FlowStage.PATTERN, state.stage)
        assertEquals(6, drafted.pattern!!.artifacts!!.panels.size)
        val fitted = send(drafted.suggestions.first()).second
        assertEquals(FlowStage.TRYON, state.stage)
        assertSame(gateway.demo!!.suit, fitted.pattern)
        assertSame(measured.measurements, state.measurements)
        assertTrue(send(fitted.suggestions.first()).second.suggestions.isEmpty())
        assertEquals(FlowStage.DONE, state.stage)
        assertEquals(1, loads)
    }

    @Test
    fun typedConfirmationAndAdvanceAreStageSpecific() = runTest {
        send(FixedDemoGateway.OPENING)
        send(" OK！")
        assertEquals(FlowStage.MEASURE, state.stage)
        send("试穿一下")
        assertEquals(FlowStage.MEASURE, state.stage)
        send("帮我做一件西装")
        assertEquals(FlowStage.PATTERN, state.stage)
        send("我想试穿")
        assertEquals(FlowStage.TRYON, state.stage)
        send("下一步")
        assertEquals(FlowStage.DONE, state.stage)
    }

    @Test
    fun questionsAndPrematureRequestsDoNotChangeTheDemo() = runTest {
        send(FixedDemoGateway.OPENING)
        send("直接去试穿")
        assertEquals(FlowStage.INFO, state.stage)
        send("下一步")
        val measured = state
        assertTrue(send("我的三围是多少？").first.contains("98.82"))
        send("先不要下一步")
        send("腰围改成 80")
        assertEquals(measured, state)
        send("制衣")
        assertTrue(send("有哪些裁片？").first.contains("后片"))
        assertEquals(FlowStage.PATTERN, state.stage)
        send("去试穿")
        val fitted = state
        assertTrue(send("看看成衣规格").first.contains("78.5"))
        assertEquals(fitted, state)
        assertEquals(1, loads)
    }
}
