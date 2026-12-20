package com.eth3rain.customtailoring.data.remote

import com.eth3rain.customtailoring.data.local.AppSettings
import com.eth3rain.customtailoring.data.local.FlowBackend
import com.eth3rain.customtailoring.di.AppJson
import com.eth3rain.customtailoring.domain.PhotoReviewException
import com.eth3rain.customtailoring.ui.flow.checkGarments
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.net.InetSocketAddress
import java.util.concurrent.LinkedBlockingQueue

class GarmentReviewTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun malformedIndicesNeverPass() {
        val a = """{"index":0,"accepted":true}"""
        for (items in listOf(a, "$a,$a", """$a,{"accepted":true}""",
            """$a,{"index":2,"accepted":true}""", """$a,{"index":1}""",
            """$a,{"index":1,"accepted":true},$a""")) {
            assertThrows(PhotoReviewException::class.java) {
                parseGarmentReview(listOf("a", "b"), """{"results":[$items]}""", AppJson)
            }
        }
    }

    @Test fun offlineDemoOnlyWhenExplicitlySelected() = runBlocking {
        val paths = listOf("a")
        val offline = AppSettings(flowBackend = FlowBackend.FIXED)
        assertTrue(checkGarments(paths, offline) { error("offline") }.canProceed)
        assertFalse(checkGarments(paths, offline.copy(useHumanet = true)) { error("unconfigured") }.canProceed)
        assertFalse(checkGarments(paths, AppSettings()) { error("unconfigured") }.canProceed)
    }

    @Test fun multipartRoutesRejectionsErrorsAndRetry() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val requests = LinkedBlockingQueue<String>()
        val replies = LinkedBlockingQueue<Pair<Int, String>>()
        server.createContext("/") { exchange ->
            exchange.use {
                requests.add(it.requestMethod + " " + it.requestURI + " " +
                    it.requestHeaders.getFirst("Content-Type") + "\n" + it.requestBody.reader().readText())
                val (status, text) = replies.poll() ?: (500 to "unexpected")
                val bytes = text.toByteArray()
                it.sendResponseHeaders(status, bytes.size.toLong())
                it.responseBody.write(bytes)
            }
        }
        server.start()
        val url = "http://127.0.0.1:${server.address.port}/v1/"
        val reviewer = HttpPhotoReviewer(CloudApi(OkHttpClient(), AppJson)) { url }
        val config = AppSettings(cloudBaseUrl = url, useHumanet = true)
        val files = (1..4).map { n -> temp.newFile("$n.jpg").apply { writeText("photo-$n") }.path }
        val one = files.take(1)
        try {
            replies.add(200 to """{"results":[{"index":1,"accepted":false,"reason":"未识别到服装"},{"index":0,"accepted":true,"view":null}]}""")
            val mixed = checkGarments(files.take(2), config, reviewer)
            assertFalse(mixed.canProceed)
            assertEquals(mapOf(files[1] to "未识别到服装"), mixed.photoProblems)
            val sent = requests.remove()
            assertTrue(sent.startsWith("POST /v1/garments/review multipart/form-data;"))
            assertEquals(2, sent.split("name=\"photos\"").size - 1)
            assertFalse(sent.contains("name=\"kind\""))
            assertTrue(sent.indexOf("photo-1") in 1 until sent.indexOf("photo-2"))

            replies.add(200 to """{"results":[{"index":0,"accepted":true,"view":"front"}]}""")
            assertFalse(reviewer.review(one).hasBothViews)
            assertTrue(requests.remove().startsWith("POST /v1/photos/review "))
            for ((code, message) in listOf(413 to "压缩", 422 to "photos", 503 to "重试", 200 to "重试")) {
                replies.add(code to "invalid")
                val error = checkGarments(one, config, reviewer)
                assertFalse(error.canProceed)
                assertTrue(error.reviewError.orEmpty().contains(message))
                requests.remove()
            }
            for (photos in listOf(one, files)) {
                val items = photos.indices.joinToString { """{"index":$it,"accepted":true}""" }
                replies.add(200 to """{"results":[$items]}""")
                assertTrue(checkGarments(photos, config, reviewer).canProceed)
                assertEquals(photos.size, requests.remove().split("name=\"photos\"").size - 1)
            }
            assertFalse(checkGarments(files + "extra", config, reviewer).canProceed)
            val large = temp.newFile("large.jpg")
            java.io.RandomAccessFile(large, "rw").use { it.setLength(6L * 1024 * 1024 + 1) }
            assertTrue(checkGarments(listOf(large.path), config, reviewer).reviewError!!.contains("压缩"))
            assertTrue(requests.isEmpty())
        } finally {
            server.stop(0)
        }
        val disconnected = checkGarments(one, config, reviewer)
        assertFalse(disconnected.canProceed)
        assertTrue(disconnected.reviewError!!.contains("重试"))
    }
}
