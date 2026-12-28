package me.sumj.wikiviewer.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue

@Composable
fun ImageScreen(path: String, model: WikiViewModel, onBack: () -> Unit) {
    val browser by model.browser.collectAsState()
    var paused by rememberSaveable(path) { mutableStateOf(false) }
    BackHandler(onBack = onBack)
    ImageViewer(
        path = path,
        label = path.substringAfterLast('/'),
        repository = model.repository,
        onClose = onBack,
        onRefresh = model::refresh,
        refreshing = browser.loading,
        paused = paused,
        onPausedChange = { paused = it },
    )
}
