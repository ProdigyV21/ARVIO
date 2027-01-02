package arvio.compat

/** What Java may answer with null although the app's code treats it as there ("platform type"). */
@Suppress("UNCHECKED_CAST")
internal fun <T> plat(v: Any?): T = v as T
