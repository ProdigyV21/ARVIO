package arvio.test

import kotlin.test.*

/** What the app counts on and Android's own tests don't touch. */
class PlatformTest {
    @Suppress("UNCHECKED_CAST") private fun <T> plat(v: Any?): T = v as T
    private fun absent(): String? = null

    /** Java hands out values that may be null without saying so; the app checks them as if they can be. */
    @Test @Suppress("SENSELESS_COMPARISON", "USELESS_ELVIS", "UNNECESSARY_SAFE_CALL") fun nullWhereNoneIsSaid() {
        val x: String = plat(absent())
        assertTrue(x == null); assertEquals("other", x ?: "other"); assertNull(x?.length); assertTrue(x.isNullOrBlank()); assertEquals(0, x.orEmpty().length)
        var seen = false; x?.let { seen = true }; assertFalse(seen)
    }

    /** A red and a blue frame of 0.2 seconds, for ever. */
    @Test fun movingPicturesMove() {
        for (x in listOf(
            "R0lGODlhCAAIAIEAAP8AAAAAAAAAAAAAACH/C05FVFNDQVBFMi4wAwEAAAAh+QQAFAAAACwAAAAACAAIAAAIDwABCBxIsKDBgwgTKkwYEAAh+QQBFAABACwAAAAACAAIAIEAAP8AAAAAAAAAAAAIDwABCBxIsKDBgwgTKkwYEAA7",
            "UklGRsQAAABXRUJQVlA4WAoAAAACAAAABwAABwAAQU5JTQYAAAAAAAAAAABBTk1GSgAAAAAAAAAAAAcAAAcAAMgAAAJWUDggMgAAADABAJ0BKggACAABQCYloAADcAD+8ut///mwP/bz/wR6Af//0uD//pcH//S4P/SkAAAAQU5NRkYAAAAAAAAAAAAHAAAHAADIAAAAVlA4IC4AAAA0AQCdASoIAAgAAAAmJaAAA3AA/vtV4///S4P/+lwf/9Lg/9Lg//rV5Vesq6AA",
        )) {
            val b = kotlin.io.encoding.Base64.decode(x); val c = object : android.content.Context() {}
            val i = kotlinx.coroutines.runBlocking { coil.ImageLoader.Builder(c).build().r.execute(coil3.request.ImageRequest.Builder(coil3.PlatformContext.INSTANCE).data(b).build()) }.image!!
            val seen = HashSet<Boolean>()
            TestApp.wait(5) {
                val o = org.jetbrains.skia.Bitmap(); o.allocN32Pixels(8, 8); i.draw(org.jetbrains.skia.Canvas(o))
                val p = o.getColor(4, 4); seen.add((p shr 16 and 255) > (p and 255)); seen.size == 2
            }
            assertEquals(2, seen.size)
        }
    }

    @Test fun textForms() {
        assertEquals("01:05 3.14 007 50%", String.format(java.util.Locale.US, "%02d:%02d %.2f %03d %d%%", 1, 5, 3.14159, 7, 50))
        assertEquals("a+b%26c%3D%C3%A9", java.net.URLEncoder.encode("a b&c=\u00e9", "UTF-8"))
        assertEquals("2027-01-02", java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }.format(java.util.Date(1798848000000L + 43200000L)))
    }

    @Test fun localServerAndClient() {
        val s = java.net.ServerSocket(0); val t = Thread { val c = s.accept(); val i = c.getInputStream(); val b = ByteArray(2000); i.read(b); c.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Length: 5\r\nX-A: b\r\n\r\nhello".encodeToByteArray()); c.close() }; t.start()
        val r = okhttp3.OkHttpClient().newCall(okhttp3.Request.Builder().url("http://127.0.0.1:${s.localPort}/x?y=1").build()).execute()
        assertEquals(200, r.code); assertEquals("b", r.header("X-A")); assertEquals("hello", r.body!!.string()); s.close()
    }

    @Test fun modelsFromJson() {
        com.arflix.tv.generated.registerGsonModels(arvio.compat.gson.ModelRegistry)
        val g = com.google.gson.Gson(); val p = com.arflix.tv.data.model.Profile(id = "a", name = "B", avatarColor = 3L)
        assertEquals(p, g.fromJson(g.toJson(p), com.arflix.tv.data.model.Profile::class.java))
        val l: List<com.arflix.tv.data.model.Profile> = g.fromJson("[" + g.toJson(p) + "]", com.google.gson.reflect.typeTokenOf<List<com.arflix.tv.data.model.Profile>>())
        assertEquals("B", l[0].name)
    }

    @Test fun addresses() {
        for (u in listOf("https://provider.test/live/channel-slug", "http://provider.test/N2Q4ZjhiMGEyYzFlNGY2ZA", "http://127.0.0.1:80/live/channel-slug"))
            assertEquals(u.substringAfter("//").substringAfter("/"), java.net.URI(u).path.removePrefix("/"))
        assertEquals("provider.test", java.net.URI("https://provider.test/a?b=c#d").host); assertEquals("b=c", java.net.URI("https://provider.test/a?b=c#d").query)
    }

    @Test fun interceptorAnswersByItself() {
        var n = 0
        val c = okhttp3.OkHttpClient.Builder().addInterceptor { x -> n++; okhttp3.Response.Builder().request(x.request()).protocol(okhttp3.Protocol.HTTP_1_1).code(200).message("OK").build() }.build()
        assertEquals(200, c.newCall(okhttp3.Request.Builder().url("http://provider.test/a").head().build()).execute().code); assertEquals(1, n)
    }

    @Test fun expressionsAsOnAndroid() {
        val r = arvio.compat.text.Regex("""\b(?:uhd|fhd|hd)\b""", RegexOption.IGNORE_CASE)
        assertEquals("nl espn 2 ", r.replace("nl espn 2 FHD", "")); assertEquals(listOf("HD", "fhd"), r.findAll("a HD b fhd").map { it.value }.toList())
        assertEquals("b-a", arvio.compat.text.Regex("(?<x>a)-(b)").replace("a-b", "$2-\${x}")); assertEquals("a", arvio.compat.text.Regex("(?<x>a)-(b)").find("a-b")!!.groups["x"]!!.value)
        assertEquals(listOf("a", "b", ""), arvio.compat.text.Regex("\\s*,\\s*").split("a , b,")); assertTrue(arvio.compat.text.Regex("a|ab").matches("ab")); assertEquals("", arvio.compat.text.Regex("x*").find("")!!.value)
        assertEquals("-a-b-", arvio.compat.text.Regex("").replace("ab", "-")); assertEquals(3000, arvio.compat.text.Regex("a").findAll("ab".repeat(3000)).count())
        val m = java.util.regex.Pattern.compile("(\\d)(x)?").matcher("1 2x"); assertTrue(m.find()); assertNull(m.group(2)); assertTrue(m.find()); assertEquals("x", m.group(2)); assertFalse(m.find())
    }
}
