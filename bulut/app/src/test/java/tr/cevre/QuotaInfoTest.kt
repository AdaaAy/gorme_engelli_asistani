package tr.cevre

import kotlinx.coroutines.runBlocking
import okhttp3.Call
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test

class QuotaInfoTest {
    @Test fun billingProblemsDoNotTriggerQuotaRetries() {
        assertEquals(Fault.BILLING, httpIssue(402).fault)
        assertEquals(Fault.BILLING, httpIssue(403, "BILLING_DISABLED").fault)
        assertNull(httpIssue(403, "BILLING_DISABLED").quota)
    }
    private fun envelope(violations: String, delay: String = "3.000001s") = """
        {"error":{"code":429,"message":"private","details":[
            {"@type":"type.googleapis.com/google.rpc.QuotaFailure","violations":[$violations]},
            {"@type":"type.googleapis.com/google.rpc.RetryInfo","retryDelay":"$delay"}
        ]}}
    """.trimIndent()

    private val rpm = """{"quotaId":"GenerateRequestsPerMinutePerProjectPerModel-FreeTier",
        "quotaMetric":"generativelanguage.googleapis.com/generate_content_free_tier_requests",
        "quotaDimensions":{"model":"private"},"quotaValue":"7"}"""

    @Test fun restHonorsLongerHeaderAndKeepsOnlySafeDiagnostics() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(429)
                .setHeader("Retry-After","12").setBody(envelope(rpm)))
            server.start()
            val provider = Gemini("fixture",Model.ROBOTICS,"LOW", Call.Factory { req ->
                Gemini.http.newCall(req.newBuilder().url(server.url("/test")).build())
            })
            val error = runCatching { provider.analyze(byteArrayOf(1), Mode.SINGLE, "") }
                .exceptionOrNull() as Issue
            assertEquals(Fault.QUOTA,error.fault)
            assertEquals(QuotaInfo(QuotaKind.MINUTE,12_000,7),error.quota)
            assertFalse("private" in error.reason)
            assertFalse("private" in error.quota.toString())
            assertEquals(1,server.requestCount)
        }
    }

    @Test fun liveDecodesRetryInfoAndRoundsUpFractionalMilliseconds() {
        val error = runCatching { LiveWire.message(envelope(rpm)) }.exceptionOrNull() as Issue
        assertEquals(QuotaInfo(QuotaKind.MINUTE,3001,7),error.quota)
        assertEquals(QuotaInfo(QuotaKind.UNKNOWN,750),
            httpIssue(1008,"Quota exceeded. Please retry in 0.75s.").quota)
    }

    @Test fun tokenLimitsCannotBecomeRequestLimits() {
        val tpm = """{"quotaMetric":"input_tokens_per_minute","quotaValue":50000}"""
        assertEquals(QuotaInfo(QuotaKind.MINUTE,3001),httpIssue(429,envelope(tpm),"2").quota)
    }

    @Test fun zeroAndDailyLimitsTakePrecedenceOverShortRetryHints() {
        val daily = """{"quotaId":"GenerateRequestsPerDayPerProjectPerModel","quotaValue":"70"}"""
        val zero = """{"quotaValue":"0"}"""
        assertEquals(QuotaInfo(QuotaKind.DAILY,3001),httpIssue(429,envelope("$rpm,$daily")).quota)
        assertEquals(QuotaInfo(QuotaKind.ZERO,3001),httpIssue(429,envelope("$zero,$daily,$rpm")).quota)
        assertEquals(QuotaKind.ZERO,httpIssue(429,"Quota exceeded for metric: example, limit: 0, model: test").quota?.kind)
    }

    @Test fun missingAndMalformedValuesDoNotImplyZeroOrDaily() {
        assertNull(httpIssue(503,"service unavailable","20").quota)
        assertEquals(QuotaInfo(),httpIssue(429,"{","-1").quota)
        assertEquals(QuotaInfo(),httpIssue(429,envelope("""{"quotaValue":{}}""","-2s"),"9".repeat(30)).quota)
        assertEquals(QuotaInfo(QuotaKind.MINUTE,3001),
            httpIssue(429,envelope("""{"quotaId":"RequestsPerMinute"}""")).quota)
    }
}
