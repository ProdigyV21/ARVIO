package androidx.hilt.navigation.compose
import androidx.compose.runtime.Composable
import androidx.lifecycle.*
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import kotlin.reflect.KClass
object HiltViewModels {
    private object Factory : ViewModelProvider.Factory { @Suppress("UNCHECKED_CAST") override fun <T : ViewModel> create(modelClass: KClass<T>, extras: CreationExtras): T = arvio.compat.di.Di.graph.viewModel(modelClass, try { extras.createSavedStateHandle() } catch (_: IllegalArgumentException) { SavedStateHandle() }) as T? ?: error("No view model ${modelClass.simpleName}") }
    fun <T : ViewModel> get(o: ViewModelStoreOwner, k: KClass<T>, key: String?): T { val p = ViewModelProvider.create(o.viewModelStore, Factory, (o as? HasDefaultViewModelProviderFactory)?.defaultViewModelCreationExtras ?: CreationExtras.Empty); return if (key == null) p[k] else p[key, k] }
}
@Composable inline fun <reified T : ViewModel> hiltViewModel(viewModelStoreOwner: ViewModelStoreOwner = checkNotNull(LocalViewModelStoreOwner.current) { "No ViewModelStoreOwner" }, key: String? = null): T = androidx.compose.runtime.remember(viewModelStoreOwner, key) { HiltViewModels.get(viewModelStoreOwner, T::class, key) }
