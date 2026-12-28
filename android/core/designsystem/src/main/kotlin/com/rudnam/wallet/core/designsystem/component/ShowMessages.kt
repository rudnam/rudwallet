package com.rudnam.wallet.core.designsystem.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch

/**
 * Shows what a page's view model has to say, as it says it: each message is taken off the list
 * ([onShown]) and stays up for as long as [show] takes, or until there's a newer one. Taking it
 * off must not end it, so this can't be an effect keyed by the list.
 */
@Composable
fun <M : Any> ShowMessages(messages: StateFlow<List<M>>, onShown: (M) -> Unit, show: suspend (M) -> Unit) {
    val shown by rememberUpdatedState(onShown)
    val current by rememberUpdatedState(show)
    LaunchedEffect(messages) {
        var showing: Job? = null
        messages.mapNotNull { it.firstOrNull() }.collect { message ->
            shown(message)
            showing?.cancel()
            showing = launch { current(message) }
        }
    }
}
