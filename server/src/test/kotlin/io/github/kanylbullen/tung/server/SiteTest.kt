package io.github.kanylbullen.tung.server

import io.github.kanylbullen.tung.core.DEFAULT_REST_SECONDS
import io.github.kanylbullen.tung.core.REPS_RULER
import io.github.kanylbullen.tung.core.WEIGHT_RULER
import io.github.kanylbullen.tung.core.progress.E1RM_MAX_REPS
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Every page of the site ([SITE_PAGES]): served, and their stylesheet and script under a versioned URL a CDN cannot keep stale. */
class SiteTest {

    @Test
    fun thePagesLinkTheirAssetsByAVersion() = tungTest {
        val versions = SITE_PAGES.map { path ->
            val response = client.get(path)
            // An email link's page without a token shows its "the link does not work" view.
            val expected = if (path in EMAIL_LINK_PAGES) HttpStatusCode.BadRequest else HttpStatusCode.OK
            assertEquals(expected, response.status, path)
            val html = response.bodyAsText()
            assertFalse("@assets@" in html, "$path: the token is replaced")
            val css = Regex("""/site/site\.css\?v=([0-9a-f]{12})""").find(html)?.groupValues?.get(1)
            val js = Regex("""/site/site\.js\?v=([0-9a-f]{12})""").find(html)?.groupValues?.get(1)
            assertTrue(css != null && css == js, "$path: $css $js")
            css
        }
        assertEquals(1, versions.toSet().size, "one version for every page")
        assertEquals(HttpStatusCode.OK, client.get("/site/site.css?v=${versions.first()}").status)
    }

    @Test
    fun theShareImageIsVersionedAndSizedForSocialCards() = tungTest {
        val image = SiteTest::class.java.getResourceAsStream("/site/og.png")!!.use(ImageIO::read)
        assertEquals(1200, image.width)
        assertEquals(630, image.height)

        val html = client.get("/").bodyAsText()
        val version = Regex("""/site/site\.css\?v=([0-9a-f]{12})""").find(html)!!.groupValues[1]
        val expectedUrl = "https://tung.xuper.fun/site/og.png?v=$version"
        assertTrue("""property="og:image" content="$expectedUrl"""" in html)
        assertTrue("""name="twitter:image" content="$expectedUrl"""" in html)

        val served = client.get("/site/og.png?v=$version")
        assertEquals(HttpStatusCode.OK, served.status)
        assertEquals(ContentType.Image.PNG, served.contentType()?.withoutParameters())
    }

    @Test
    fun theLandingPageDemoMatchesCoreConstants() {
        val js = SiteTest::class.java.getResource("/site/home.js")!!.readText()
        val html = SiteTest::class.java.getResource("/site/index.html")!!.readText()

        fun jsNumber(name: String): Double =
            Regex("""var\s+$name\s*=\s*([0-9]+(?:\.[0-9]+)?)\s*;""").find(js)?.groupValues?.get(1)?.toDouble()
                ?: error("$name not found in /site/home.js")

        assertEquals(WEIGHT_RULER.max, jsNumber("WEIGHT_MAX"))
        assertEquals(WEIGHT_RULER.segments[1].from, jsNumber("WEIGHT_SPLIT"))
        assertEquals(WEIGHT_RULER.segments[0].step, jsNumber("WEIGHT_STEP_LOW"))
        assertEquals(WEIGHT_RULER.segments[1].step, jsNumber("WEIGHT_STEP_HIGH"))
        assertEquals(WEIGHT_RULER.segments[0].labelEvery, jsNumber("WEIGHT_LABEL_LOW"))
        assertEquals(WEIGHT_RULER.segments[1].labelEvery, jsNumber("WEIGHT_LABEL_HIGH"))
        assertEquals(REPS_RULER.segments[0].from, jsNumber("REPS_MIN"))
        assertEquals(REPS_RULER.max, jsNumber("REPS_MAX"))
        assertEquals(REPS_RULER.segments[0].step, jsNumber("REPS_STEP"))
        assertEquals(REPS_RULER.segments[0].labelEvery, jsNumber("REPS_LABEL"))
        assertEquals(E1RM_MAX_REPS, jsNumber("E1RM_MAX_REPS").toInt())
        assertEquals(DEFAULT_REST_SECONDS, jsNumber("DEFAULT_REST_SECONDS").toInt())

        val rulerMax = Regex("""<input\s+id="ruler"[^>]*\bmax="([0-9]+)"""").find(html)?.groupValues?.get(1)?.toInt()
        assertEquals(WEIGHT_RULER.lastTick, rulerMax)
    }

    @Test
    fun theLandingPageScriptIdsExistInIndexHtml() {
        val js = SiteTest::class.java.getResource("/site/home.js")!!.readText()
        val html = SiteTest::class.java.getResource("/site/index.html")!!.readText()
        val ids = Regex("""document\.getElementById\("([^"]+)"\)""").findAll(js).map { it.groupValues[1] }.toSet()
        assertTrue(ids.isNotEmpty())
        for (id in ids) {
            assertTrue("""id="$id"""" in html, """Missing id="$id" referenced by home.js in index.html""")
        }
    }
}
