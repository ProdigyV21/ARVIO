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

}
