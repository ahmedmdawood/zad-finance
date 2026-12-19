package com.ahmed.zad

import android.app.Application
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.cancel

/**
 * Keeps track of every MainViewModel a test builds.
 *
 * The view model runs its database flows in viewModelScope, which outlives a
 * single test. When the test closes the database in @After, those collectors
 * fail, and kotlinx-coroutines-test reports the leftover failure inside the
 * next test ("uncaught exceptions before the test started"). Cancelling the
 * scopes before the database goes away keeps the suite deterministic.
 */
internal object TestVms {

    private val live = mutableListOf<MainViewModel>()

    fun create(app: Application): MainViewModel = MainViewModel(app).also { live += it }

    fun cancelAll() {
        live.forEach { runCatching { it.viewModelScope.cancel() } }
        live.clear()
    }
}
