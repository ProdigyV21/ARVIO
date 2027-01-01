"""Exact replacements in single Android files: (file, old text, new text). Each old text must occur once."""
PATCHES = [
    # The screen with a crash report is a screen of its own process on Android.
    ("com/arflix/tv/MainActivity.kt", """            val crashIntent = android.content.Intent(this, com.arflix.tv.ui.screens.crash.CrashReportActivity::class.java).apply {
                putExtra(com.arflix.tv.ui.screens.crash.CrashReportActivity.EXTRA_CRASH_ID, crashId)
                putExtra(com.arflix.tv.ui.screens.crash.CrashReportActivity.EXTRA_CRASH_MSG, crashMsg)
                putExtra(com.arflix.tv.ui.screens.crash.CrashReportActivity.EXTRA_CRASH_TIME, crashTime)
                putExtra(com.arflix.tv.ui.screens.crash.CrashReportActivity.EXTRA_CRASH_PROVIDER, crashProvider)
            }
            startActivity(crashIntent)
""", ""),
    # A page in a web view reaches the app by name on Android, and through a list of calls here.
    ("com/arflix/tv/remote/PhoneRemoteActivity.kt", """addJavascriptInterface(Bridge(tv, this), "ArvioPhone")""",
     """Bridge(tv, this).let { b ->
                        addJavascriptInterface("ArvioPhone", mapOf<String, (List<Any?>) -> Any?>(
                            "tick" to { b.tick() },
                            "paired" to { a -> b.paired(a.getOrNull(0).toString(), a.getOrNull(1).toString(), a.getOrNull(2).toString()) },
                            "unpaired" to { b.unpaired() },
                            "close" to { b.close() },
                            "tvs" to { b.tvs() },
                            "playHere" to { a -> b.playHere(a.getOrNull(0).toString()) },
                        ))
                    }"""),
]
