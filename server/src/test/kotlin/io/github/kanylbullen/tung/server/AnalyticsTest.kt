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
    fun withAnalyticsTheLandingPageAloneLoadsTheTracker() = tungTest(analytics = analytics) {
        val landing = client.get("/")
        assertTrue(analytics.scriptTag in landing.bodyAsText())
        assertEquals(listOf(siteCsp(analytics)), landing.headers.getAll(CSP_HEADER))
        assertTrue("script-src 'self' https://stats.example.org;" in siteCsp(analytics))
        assertTrue("connect-src 'self' https://stats.example.org;" in siteCsp(analytics))
        for (path in SITE_PAGES - "/") {
            val response = client.get(path)
            assertFalse("stats.example.org" in response.bodyAsText(), path)
            assertEquals(listOf(SITE_CSP), response.headers.getAll(CSP_HEADER), path)
        }
    }

    @Test
    fun withAnalyticsTheTextsSayTheFrontPageCounts() = tungTest(analytics = analytics) {
        for (path in SITE_PAGE_FILES.keys) {
            assertFalse("counted:" in client.get(path).bodyAsText(), "$path: a block marker is left")
        }
        val privacy = client.get("/privacy").bodyAsText()
        assertTrue("Visit statistics" in privacy && "Besöksstatistik" in privacy)
        assertFalse("on this site.</p>" in privacy)
        assertFalse("Zero tracking" in client.get("/").bodyAsText())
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
