package caller

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import com.vincenthzr.locationspoofer.data.model.SavedLocation
import com.vincenthzr.locationspoofer.data.repository.SettingsRepository
import com.vincenthzr.locationspoofer.utils.SettingsManager
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After

// 单线程、同步返回的替身。只验证调用顺序和 Job 取消，不模拟 Android 调度。
object Dispatchers {
    val Main = kotlinx.coroutines.Dispatchers.Unconfined
    val IO = Main
}

enum class AppMapType { NORMAL }
enum class MapEngine { AUTO }

data class Screen(
    val savedLocations: List<SavedLocation> = emptyList(),
    val appCoordinateSystems: Map<String, String> = emptyMap(),
    val mockWifi: Boolean = false,
    val mockCell: Boolean = false,
    val mockBluetooth: Boolean = false,
    val enableJitter: Boolean = false,
    val altitudeInput: String = "",
    val altitudeVariationM: Int = 0,
    val satelliteCountInput: String = "",
    val amapApiKey: String = "",
    val baiduApiKey: String = "",
    val googleApiKey: String = "",
    val mapType: AppMapType = AppMapType.NORMAL,
    val mapEngine: MapEngine = MapEngine.AUTO
)

class MainViewModel {
    private var uncaught: Throwable? = null
    val viewModelScope = CoroutineScope(Dispatchers.Main + CoroutineExceptionHandler { _, e -> uncaught = e })
    val context = this
    val contentResolver = this
    fun openInputStream(uri: Uri) = uri.text.byteInputStream()

    val sql = SqlStore()
    val environmentDao = sql.dao
    val prefs = SharedPreferences()
    val settingsRepository = SettingsRepository(SettingsManager(Context(prefs)))
    val _uiState = MutableStateFlow(Screen())
    val before = listOf(SavedLocation("original", 1.0, 2.0, sourceLocationId = 42))
    val favorites get() = settingsRepository.getSavedLocations()
    val routes get() = sql.snapshot()
    val coords get() = settingsRepository.getAppCoordinateSystems()
    val writes get() = prefs.applies + prefs.commits
    val routeAttempts get() = sql.attempts
    val keyWrites get() = prefs.keyWrites

    fun close() {
        viewModelScope.cancel()
        sql.close()
        uncaught?.let { throw it }
    }
}

abstract class ImportTest {
    protected val vm = MainViewModel()
    protected val output = mutableListOf<com.vincenthzr.locationspoofer.data.db.ImportResult>()

    protected fun start(text: String) = vm.importEnvironmentData(Uri(text)) { output.add(it) }

    @After fun close() = vm.close()
}
