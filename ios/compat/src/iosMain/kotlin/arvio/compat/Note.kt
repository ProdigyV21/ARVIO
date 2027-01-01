package arvio.compat

/** A line in the device's log. Only the first text may be Kotlin's: what follows it goes to C as it is, and "%@" then crashes. */
fun note(s: String) = platform.Foundation.NSLog(s.replace("%", "%%"))
