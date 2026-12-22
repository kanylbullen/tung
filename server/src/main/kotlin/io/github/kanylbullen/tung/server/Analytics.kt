package io.github.kanylbullen.tung.server

import java.net.URI

/** The tracker the site's plain pages load: its script's [scriptUrl] and the [websiteId] it reports as. */
data class AnalyticsConfig(val scriptUrl: String, val websiteId: String) {
    /** `https://host[:port]`, what the pages' CSP has to name: the script comes from there and reports there. */
    val origin: String = URI(scriptUrl).let { "https://${it.rawAuthority}" }

    /** Do Not Track is respected; both values are checked by [of], so neither can leave its attribute. */
    val scriptTag: String =
        """<script async defer src="$scriptUrl" data-website-id="$websiteId" data-do-not-track="true"></script>"""

    companion object {
        private val SCRIPT_URL = Regex("""https://[A-Za-z0-9.-]+(:[0-9]{1,5})?/[A-Za-z0-9._~/-]+""")
        private val WEBSITE_ID = Regex("""[A-Za-z0-9_-]{1,64}""")

        fun of(scriptUrl: String?, websiteId: String?): AnalyticsConfig? {
            if (scriptUrl == null && websiteId == null) return null
            if (scriptUrl == null || websiteId == null) {
                throw ConfigException("TUNG_ANALYTICS_SCRIPT_URL and TUNG_ANALYTICS_WEBSITE_ID are set together or not at all.")
            }
            if (!SCRIPT_URL.matches(scriptUrl)) {
                throw ConfigException("TUNG_ANALYTICS_SCRIPT_URL must be an https URL of a script, got '$scriptUrl'.")
            }
            if (!WEBSITE_ID.matches(websiteId)) {
                throw ConfigException("TUNG_ANALYTICS_WEBSITE_ID must be letters, digits, '-' or '_', got '$websiteId'.")
            }
            return AnalyticsConfig(scriptUrl, websiteId)
        }
    }
}
