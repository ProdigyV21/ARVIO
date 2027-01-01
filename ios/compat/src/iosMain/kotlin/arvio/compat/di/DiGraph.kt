package arvio.compat.di
import kotlin.reflect.KClass
/** What prepare.py writes in place of Hilt's generated code. */
interface DiGraph { fun viewModel(type: KClass<*>, handle: androidx.lifecycle.SavedStateHandle): androidx.lifecycle.ViewModel?; fun entryPoint(type: KClass<*>): Any?; fun worker(type: KClass<*>, params: androidx.work.WorkerParameters): androidx.work.ListenableWorker? }
object Di { lateinit var graph: DiGraph }
