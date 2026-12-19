package com.eth3rain.customtailoring.flow

import com.eth3rain.customtailoring.data.local.BackendSampleStore
import com.eth3rain.customtailoring.di.AppJson
import com.eth3rain.customtailoring.domain.FlowBlock
import com.eth3rain.customtailoring.domain.FlowEvent
import com.eth3rain.customtailoring.domain.FlowMessage
import com.eth3rain.customtailoring.domain.FlowModule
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
    private fun session(module: FlowModule) = FixedDemoGateway(module) {
        loads++
        fun sample(name: String) = File("src/main/assets/backend/$name").readText()
        FixedDemo(
            HumanetMeasurement.decode(sample("humanet-measurements.json")),
            BackendSampleStore.parse(sample("sample.json")),
            AppJson.decodeFromString(sample("soma-fixed-suit.json")),
        )
    }

    private var gateway = session(FlowModule.MEASURE)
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

    private suspend fun assertEnded(block: FlowBlock, next: FlowModule?) {
        assertTrue(block.suggestions.isEmpty())
        assertTrue(gateway.finished(state))
        assertEquals(next, gateway.nextModule)
        for (text in listOf("下一步", "试穿一下", "帮我制作西装", "去制版", "继续")) {
            val user = FlowMessage(2L, FlowRole.USER, text)
            val events = gateway.chat(FlowRequest(state, emptyList(), emptyList(), user)).toList()
            assertEquals(listOf(FlowEvent.Done), events)
        }
        assertEquals(1, loads)
    }

    @Test
    fun measureStopsAtBodyAndOffersFitting() = runTest {
        val opening = send(FixedDemoGateway.OPENING).second
        assertFalse(gateway.finished(state))
        for (text in listOf("先试穿", "去制版", "不确认", "下一步是什么？")) {
            send(text)
            assertEquals(FlowStage.INFO, state.stage)
            assertNull(state.measurements)
            assertNull(state.pattern)
        }
        val result = send(opening.suggestions.single()).second
        assertEquals(FlowStage.MEASURE, state.stage)
        assertSame(gateway.demo!!.measurement.body, state.measurements)
        assertNull(state.pattern)
        assertEnded(result, FlowModule.TRYON)
    }

    @Test
    fun fittingStartsIndependentlyAndOffersPattern() = runTest {
        gateway = session(FlowModule.TRYON)
        state = FlowState(stage = FlowModule.TRYON.start)
        assertFalse(gateway.finished(state))
        val result = send(FixedDemoGateway.opening(FlowModule.TRYON)).second
        assertSame(gateway.demo!!.measurement.body, state.measurements)
        assertSame(gateway.demo!!.suit, result.pattern)
        assertEnded(result, FlowModule.PATTERN)
    }

    @Test
    fun patternStartsIndependentlyAndEndsDemo() = runTest {
        gateway = session(FlowModule.PATTERN)
        state = FlowState(stage = FlowModule.PATTERN.start)
        assertFalse(gateway.finished(state))
        val result = send(FixedDemoGateway.opening(FlowModule.PATTERN)).second
        assertSame(gateway.demo!!.draft, result.pattern)
        assertEquals(6, result.pattern!!.artifacts!!.panels.size)
        assertEnded(result, null)
    }
}
