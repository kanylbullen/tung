package io.github.kanylbullen.tung.server

import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AnalyticsTest {

    private val analytics = AnalyticsConfig("https://stats.example.org/tracker.js", "abc123")

    @Test
    fun withoutAnalyticsNoPageLoadsATrackerOrSaysItCounts() = tungTest {
        for (path in SITE_PAGES) {
            val html = client.get(path).bodyAsText()
            assertFalse("data-website-id" in html, path)
            assertFalse("counted:" in html, "$path: a block marker is left")
        }
        assertTrue("no tracking in the apps or on this site" in client.get("/privacy").bodyAsText())
        assertTrue("Zero tracking" in client.get("/").bodyAsText())
    }

    @Test
    fun withAnalyticsThePlainPagesLoadTheTrackerAndSaySo() = tungTest(analytics = analytics) {
        for (path in SITE_PAGE_FILES.keys) {
            val response = client.get(path)
            val html = response.bodyAsText()
            assertTrue(analytics.scriptTag in html, path)
            assertFalse("counted:" in html, "$path: a block marker is left")
            assertEquals(listOf(siteCsp(analytics)), response.headers.getAll(CSP_HEADER), path)
        }
        assertTrue("script-src 'self' https://stats.example.org;" in siteCsp(analytics))
        assertTrue("connect-src 'self' https://stats.example.org;" in siteCsp(analytics))
        val privacy = client.get("/privacy").bodyAsText()
        assertTrue("Visit statistics" in privacy && "Besöksstatistik" in privacy)
        assertFalse("on this site.</p>" in privacy)
        assertFalse("Zero tracking" in client.get("/").bodyAsText())
    }

    @Test
    fun thePagesWithATokenInTheirAddressNeverLoadTheTracker() = tungTest(analytics = analytics) {
        for (path in EMAIL_LINK_PAGES) {
            val response = client.get("$path?token=nothing")
            assertFalse("stats.example.org" in response.bodyAsText(), path)
            assertEquals(listOf(SITE_CSP), response.headers.getAll(CSP_HEADER), path)
        }
    }

    @Test
    fun aHalfSetOrUnsafeSettingStopsTheServer() {
        assertFailsWith<ConfigException> { AnalyticsConfig.of("https://stats.example.org/tracker.js", null) }
        assertFailsWith<ConfigException> { AnalyticsConfig.of("http://stats.example.org/tracker.js", "a") }
        assertFailsWith<ConfigException> { AnalyticsConfig.of("https://stats.example.org/t.js\"x", "a") }
        assertFailsWith<ConfigException> { AnalyticsConfig.of("https://stats.example.org/tracker.js", "a b") }
        assertEquals(null, AnalyticsConfig.of(null, null))
    }
}
