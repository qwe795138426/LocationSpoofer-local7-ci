package androidx.lifecycle

import com.vincenthzr.locationspoofer.viewmodel.MainViewModel
import kotlinx.coroutines.CoroutineScope

val MainViewModel.viewModelScope: CoroutineScope get() = scope
