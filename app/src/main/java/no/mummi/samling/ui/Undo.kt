package no.mummi.samling.ui

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Called after something was deleted, with its id and name: the app shows "Deleted - Undo" on whatever
 * screen is showing. Screens that delete things use this instead of showing messages themselves.
 */
val LocalUndoDelete = staticCompositionLocalOf<(id: String, name: String) -> Unit> { { _, _ -> } }
