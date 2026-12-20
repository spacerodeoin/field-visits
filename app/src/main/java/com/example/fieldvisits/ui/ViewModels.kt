package com.example.fieldvisits.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.fieldvisits.data.Outcome
import com.example.fieldvisits.data.Visit
import com.example.fieldvisits.data.VisitRepository
import com.example.fieldvisits.sync.FakeConnectivity
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class TodayViewModel(
    private val repository: VisitRepository,
    val connectivity: FakeConnectivity,
) : ViewModel() {
    /** null while the first database read is in flight, so the screen doesn't flash "no visits". */
    val visits: StateFlow<List<Visit>?> = repository.observeToday()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun syncNow() = repository.requestSync()

    fun setSignal(hasSignal: Boolean) {
        connectivity.online.value = hasSignal
    }
}

class LogVisitViewModel(private val repository: VisitRepository) : ViewModel() {
    fun save(shopName: String, outcome: Outcome, note: String, photoPath: String?, onSaved: () -> Unit) {
        viewModelScope.launch {
            repository.save(shopName, outcome, note, photoPath)
            onSaved()
        }
    }
}
