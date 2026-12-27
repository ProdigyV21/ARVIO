package com.arflix.tv.data.news

/**
 * Many feeds link a thumbnail of a picture the publisher also serves at full size under a slightly
 * different address. Every rule here was checked against the publisher's own pictures. The feed's
 * address is kept next to the larger one ([NewsArticle.smallImageUrl]) for the picture that lacks it.
 */
object NewsPictures {
    private class Rule(val site: String, val pattern: Regex, val replacement: String)

    private val rules = listOf(
        Rule("bbci.co.uk", Regex("/240/"), "/1024/"),
        Rule("nu.nl", Regex("_sqr256"), "_wd1280"),
        Rule("volkskrant", Regex("/feature-crop/320/320/"), "/feature-crop/1200/800/"),
        Rule("spiegel", Regex("_w520_r2\\.08_"), "_w1200_r1.778_"),
        Rule("n-tv.de", Regex("/Img_4_3/250/"), "/Img_16_9/1200/"),
        Rule("dw.com", Regex("_302\\.jpg"), "_605.jpg"),
        Rule("heise", Regex("/geometry/450/"), "/geometry/1200/"),
        Rule("srf", Regex("/320ws/"), "/1280ws/"),
        Rule("nzz", Regex("\\?.*$"), "?width=1280&height=720&fit=crop&quality=75&auto=webp"),
        Rule("rtp.pt", Regex("\\?w=350\\b"), "?w=1200"),
        Rule("ceskatelevize", Regex("\\?width=360\\b"), "?width=1280"),
        Rule("yit.co.il", Regex("_medium\\.jpg$"), "_x-large.jpg"),
        Rule("rappler", Regex("\\?.*$"), "?w=1280"),
        Rule("cnnbrasil", Regex("\\?w=200\\b"), "?w=1200"),
        Rule("eluniversal", Regex("\\bwidth=500\\b"), "width=1200"),
        Rule("heraldcorp", Regex("_T1\\.jpg"), "_P1.jpg"),
        Rule("yna.co.kr", Regex("_P2\\.jpg"), "_P4.jpg"),
        // The page's own picture is 1920 wide and over half a megabyte.
        Rule("aljazeera", Regex("resize=1920%2C1440"), "resize=1200%2C900"),
    )

    /** The address of the large version of [url], or [url] itself when no larger one is known. */
    fun large(url: String): String {
        val host = runCatching { java.net.URI(url.substringBefore('?')).host }.getOrNull()?.lowercase() ?: return url
        val rule = rules.firstOrNull { it.site in host && it.pattern.containsMatchIn(url) } ?: return url
        return rule.pattern.replaceFirst(url, rule.replacement)
    }
}
