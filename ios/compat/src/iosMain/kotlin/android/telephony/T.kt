package android.telephony
/** iOS no longer tells the SIM's country, so the app goes by time zone and region. */
class TelephonyManager { val networkCountryIso: String get() = ""; val simCountryIso: String get() = "" }
