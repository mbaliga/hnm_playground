package dev.hnm.workbench.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.backhandler.BackHandler

/** A swipe from the left edge, as everywhere else on iPhone and iPad. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
actual fun WorkspaceBackHandler(onBack: () -> Unit) = BackHandler(enabled = true, onBack = onBack)
