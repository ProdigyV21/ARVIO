package android.app.usage
class StorageStats { val appBytes: Long get() = 0; val dataBytes: Long get() = 0; val cacheBytes: Long get() = 0 }
class StorageStatsManager { fun queryStatsForPackage(u: java.util.UUID, p: String, h: Any): StorageStats = throw java.io.IOException("iOS does not tell"); fun queryStatsForUid(u: java.util.UUID, i: Int): StorageStats = throw java.io.IOException("iOS does not tell") }
