package no.mummi.samling.ui

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Called after something was deleted, with its id and name: the app shows "Deleted - Undo" on whatever
 * screen is showing. Screens that delete things use this instead of showing messages themselves.
 */
/** The app-wide snackbar host, so a screen can show a short message (null in previews and tests). */
val LocalSnackbarHost = staticCompositionLocalOf<androidx.compose.material3.SnackbarHostState?> { null }

val LocalUndoDelete = staticCompositionLocalOf<(id: String, name: String) -> Unit> { { _, _ -> } }
