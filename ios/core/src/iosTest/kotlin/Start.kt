package arvio.test

/** What Shell.start does before the app opens, as far as the tests need it. */
@Suppress("unused", "DEPRECATION") @OptIn(kotlin.experimental.ExperimentalNativeApi::class, ExperimentalStdlibApi::class) @EagerInitialization
private val start = run { arvio.compat.gson.ModelRegistry.fill = { com.arflix.tv.generated.registerGsonModels(it) }; com.arflix.tv.generated.registerRetrofitServices() }
