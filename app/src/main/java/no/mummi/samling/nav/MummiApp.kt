package no.mummi.samling.nav

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import no.mummi.samling.ui.LocalUndoDelete
import no.mummi.samling.ui.screens.TrashScreen
import no.mummi.samling.ui.screens.ReviewTypesScreen
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.ViewCarousel
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import no.mummi.samling.MummiApplication
import no.mummi.samling.data.ViewMode
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.navArgument
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import no.mummi.samling.R
import no.mummi.samling.data.PhotoKind
import no.mummi.samling.ui.EditViewModel
import no.mummi.samling.ui.screens.CameraScreen
import no.mummi.samling.ui.screens.CollectionScreen
import no.mummi.samling.ui.screens.DetailScreen
import no.mummi.samling.ui.screens.EditItemScreen
import no.mummi.samling.ui.screens.CatalogDetailScreen
import no.mummi.samling.ui.screens.CatalogScreen
import no.mummi.samling.ui.screens.OverviewScreen
import no.mummi.samling.ui.screens.WishlistScreen
import no.mummi.samling.ui.screens.SettingsScreen
import no.mummi.samling.ui.screens.SuggestionScreen

/** A re-read result waiting for the user to confirm that it replaces the item's match and facts. */
private data class PendingMatch(val itemId: String, val catalogId: String?, val type: no.mummi.samling.data.Category?)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MummiApp() {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val route = backStackEntry?.destination?.route
    val topLevel = TopLevel.entries.firstOrNull { it.route == route }
    val onCamera = route == Routes.CAMERA
    val extraTitle = when (route) {
        Routes.SUGGEST -> R.string.title_suggest
        Routes.SETTINGS -> R.string.title_settings
        Routes.SETTINGS_PAGE -> backStackEntry?.arguments?.getString("page")
            ?.let { name -> no.mummi.samling.ui.screens.SettingsPage.entries.firstOrNull { it.name == name }?.title }
            ?: R.string.title_settings
        Routes.TRASH -> R.string.title_trash
        Routes.REVIEW_TYPES -> R.string.title_review_types
        else -> null
    }

    // "Deleted - Undo" is shown here, on whatever screen is open, so screens only report what they deleted.
    val context = LocalContext.current
    val resources = androidx.compose.ui.platform.LocalResources.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var pendingMatch by remember { mutableStateOf<PendingMatch?>(null) }
    val undoDelete: (String, String) -> Unit = { id, name ->
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            val result = snackbar.showSnackbar(
                message = resources.getString(R.string.snackbar_deleted, name),
                actionLabel = resources.getString(R.string.action_undo),
                duration = SnackbarDuration.Long,
            )
            if (result == SnackbarResult.ActionPerformed) (context.applicationContext as MummiApplication).repository.restore(id)
        }
    }

    CompositionLocalProvider(LocalUndoDelete provides undoDelete, no.mummi.samling.ui.LocalSnackbarHost provides snackbar) {
    val appSettings = (context.applicationContext as MummiApplication).settings
    pendingMatch?.let { p ->
        val app = context.applicationContext as MummiApplication
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { pendingMatch = null },
            title = { Text(stringResource(R.string.match_replace_title)) },
            text = { Text(stringResource(R.string.match_replace_text)) },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    pendingMatch = null
                    scope.launch { app.repository.applyRecognition(p.itemId, app.catalog.find(p.catalogId), p.type) }
                }) { Text(stringResource(R.string.match_replace_confirm)) }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { pendingMatch = null }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
    val nameAsked by appSettings.nameAsked.collectAsState()
    val savedName by appSettings.userName.collectAsState()
    if (!nameAsked && savedName == null) {
        var typed by remember { mutableStateOf("") }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { appSettings.markNameAsked() },
            title = { Text(stringResource(R.string.name_prompt_title)) },
            text = {
                Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.settings_name_help))
                    androidx.compose.material3.OutlinedTextField(
                        value = typed, onValueChange = { typed = it.take(40) }, singleLine = true,
                        label = { Text(stringResource(R.string.settings_name_label)) },
                    )
                }
            },
            confirmButton = {
                androidx.compose.material3.TextButton(
                    enabled = typed.isNotBlank(),
                    onClick = { appSettings.setUserName(typed); appSettings.markNameAsked() },
                ) { Text(stringResource(R.string.action_save)) }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { appSettings.markNameAsked() }) { Text(stringResource(R.string.name_prompt_skip)) }
            },
        )
    }
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            if (topLevel != null) {
                TopAppBar(
                    title = { Text(stringResource(topLevel.title)) },
                    actions = {
                        if (topLevel == TopLevel.Samling) {
                            IconButton(onClick = { navController.navigate(Routes.newItem()) }) {
                                Icon(Icons.Rounded.Add, stringResource(R.string.action_add_manually))
                            }
                            ViewModeMenu()
                            IconButton(onClick = { navController.navigate(Routes.SETTINGS) }) {
                                Icon(Icons.Rounded.Settings, stringResource(R.string.title_settings))
                            }
                        }
                    },
                )
            } else if (onCamera || extraTitle != null) {
                TopAppBar(
                    title = { Text(stringResource(extraTitle ?: R.string.title_kamera)) },
                    navigationIcon = {
                        IconButton(onClick = { navController.popBackStack() }) {
                            Icon(
                                Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.action_back),
                            )
                        }
                    },
                )
            }
        },
        bottomBar = {
            if (topLevel != null) {
                NavigationBar {
                    TopLevel.entries.forEach { dest ->
                        NavigationBarItem(
                            selected = dest == topLevel,
                            onClick = {
                                navController.navigate(dest.route) {
                                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(dest.icon, contentDescription = null) },
                            label = { Text(stringResource(dest.label)) },
                        )
                    }
                }
            }
        },
        floatingActionButton = {
            if (topLevel == TopLevel.Samling) {
                ExtendedFloatingActionButton(
                    onClick = { navController.navigate(Routes.camera(false, PhotoKind.Motif)) },
                    icon = { Icon(Icons.Rounded.PhotoCamera, contentDescription = null) },
                    text = { Text(stringResource(R.string.action_take_photo)) },
                )
            }
        },
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = TopLevel.Samling.route,
            modifier = Modifier.padding(padding).consumeWindowInsets(padding),
        ) {
            composable(TopLevel.Samling.route) {
                CollectionScreen(
                    onOpenItem = { navController.navigate(Routes.detail(it)) },
                    onAdd = { navController.navigate(Routes.newItem()) },
                )
            }
            val openCatalog = { id: String -> navController.navigate(Routes.catalogDetail(id)) }
            composable(TopLevel.Katalog.route) { CatalogScreen(onOpen = openCatalog) }
            composable(TopLevel.Onsker.route) { WishlistScreen(onOpenCatalog = openCatalog) }
            composable(TopLevel.Oversikt.route) { OverviewScreen(onOpenCatalog = openCatalog) }
            composable(
                Routes.CATALOG_DETAIL,
                arguments = listOf(navArgument("id") { type = NavType.StringType }),
            ) {
                CatalogDetailScreen(
                    onBack = { navController.popBackStack() },
                    onOpenOwned = { navController.navigate(Routes.detail(it)) },
                )
            }
            val photoArg = { name: String ->
                navArgument(name) { type = NavType.StringType; nullable = true; defaultValue = null }
            }
            val openCamera = { kind: PhotoKind -> navController.navigate(Routes.camera(true, kind)) }
            composable(Routes.NEW, arguments = listOf(photoArg("motif"), photoArg("motifBack"), photoArg("bottom"), photoArg("catalog"), photoArg("name"), photoArg("type"), photoArg("sticker"), photoArg("hangTag"), photoArg("sealed"), photoArg("parts"))) { entry ->
                EditItemScreen(
                    onBack = { navController.popBackStack() },
                    onCamera = openCamera,
                    onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                    results = entry.savedStateHandle,
                )
            }
            composable(
                Routes.EDIT,
                arguments = listOf(navArgument("id") { type = NavType.StringType }),
            ) { entry ->
                EditItemScreen(
                    onBack = { navController.popBackStack() },
                    onCamera = openCamera,
                    onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                    results = entry.savedStateHandle,
                )
            }
            composable(
                Routes.CAMERA,
                arguments = listOf(
                    navArgument("result") { type = NavType.BoolType; defaultValue = false },
                    navArgument("kind") { type = NavType.StringType; defaultValue = PhotoKind.Motif.name },
                ),
            ) { entry ->
                val forResult = entry.arguments?.getBoolean("result") ?: false
                val kind = PhotoKind.valueOf(entry.arguments?.getString("kind") ?: PhotoKind.Motif.name)
                CameraScreen(
                    initialKind = kind,
                    guided = !forResult,
                    // Single photo handed back to the screen that asked for it (form / suggestion).
                    onCaptured = { taken, name ->
                        navController.previousBackStackEntry?.savedStateHandle?.set(
                            when (taken) {
                                PhotoKind.Motif -> EditViewModel.KEY_MOTIF_RESULT
                                PhotoKind.MotifBack -> EditViewModel.KEY_MOTIF_BACK_RESULT
                                PhotoKind.Bottom -> EditViewModel.KEY_BOTTOM_RESULT
                            },
                            name,
                        )
                        navController.popBackStack()
                    },
                    // Guided run done: with a side 1 photo go to recognition, otherwise straight to the form.
                    onFinished = { photos ->
                        val target = photos[PhotoKind.Motif]?.let {
                            Routes.suggest(it, photos[PhotoKind.MotifBack], photos[PhotoKind.Bottom])
                        } ?: Routes.newItem(
                            motifBack = photos[PhotoKind.MotifBack],
                            bottom = photos[PhotoKind.Bottom],
                        )
                        navController.navigate(target) { popUpTo(Routes.CAMERA) { inclusive = true } }
                    },
                )
            }
            composable(
                Routes.SUGGEST,
                arguments = listOf(navArgument("photo") { type = NavType.StringType }, photoArg("second"), photoArg("bottom"), photoArg("item")),
            ) { entry ->
                SuggestionScreen(
                    onRetake = {
                        navController.navigate(Routes.camera(false, PhotoKind.Motif)) {
                            popUpTo(Routes.SUGGEST) { inclusive = true }
                        }
                    },
                    onConfirm = { photo, second, bottom, candidate, type, tags, forItem ->
                        if (forItem != null) {
                            // Tags seen on the photos are saved right away; only the match itself is asked about.
                            val app = context.applicationContext as MummiApplication
                            scope.launch { app.repository.markTagsSeen(forItem, tags.sticker, tags.hangTag, tags.sealed, tags.parts) }
                            // Re-read an existing item: ask before the facts of the new match replace the old ones.
                            pendingMatch = PendingMatch(forItem, candidate?.catalogId, type)
                            navController.popBackStack()
                        } else navController.navigate(
                            Routes.newItem(photo, second, bottom, candidate?.catalogId, candidate?.name, type?.name, tags.sticker, tags.hangTag, tags.sealed, no.mummi.samling.data.SetParts.encode(tags.parts))
                        ) { popUpTo(Routes.SUGGEST) { inclusive = true } }
                    },
                    onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                    onTakeSecondSide = { navController.navigate(Routes.camera(true, PhotoKind.MotifBack)) },
                    results = entry.savedStateHandle,
                )
            }
            composable(Routes.SETTINGS) {
                SettingsScreen(onOpenPage = { navController.navigate(Routes.settingsPage(it.name)) })
            }
            composable(Routes.SETTINGS_PAGE, arguments = listOf(navArgument("page") { type = NavType.StringType })) { entry ->
                val page = no.mummi.samling.ui.screens.SettingsPage.entries.firstOrNull { it.name == entry.arguments?.getString("page") }
                    ?: no.mummi.samling.ui.screens.SettingsPage.Sharing
                no.mummi.samling.ui.screens.SettingsPageScreen(
                    page = page,
                    onOpenTrash = { navController.navigate(Routes.TRASH) },
                    onOpenReviewTypes = { navController.navigate(Routes.REVIEW_TYPES) },
                )
            }
            composable(Routes.REVIEW_TYPES) { ReviewTypesScreen(onDone = { navController.popBackStack() }) }
            composable(Routes.TRASH) { TrashScreen() }
            composable(
                Routes.DETAIL,
                arguments = listOf(navArgument("id") { type = NavType.StringType }),
            ) {
                DetailScreen(
                    onBack = { navController.popBackStack() },
                    onEdit = { navController.navigate(Routes.edit(it)) },
                    onRecognize = { item ->
                        item.motifPhotoPath?.let { navController.navigate(Routes.suggest(it, item.motifBackPhotoPath, item.bottomPhotoPath, item.id)) }
                    },
                )
            }
        }
    }
    } // CompositionLocalProvider
}

/** Top bar action to pick how the collection is shown: grid, list or gallery. */
@Composable
private fun ViewModeMenu() {
    val settings = (LocalContext.current.applicationContext as MummiApplication).settings
    val mode by settings.viewMode.collectAsState()
    var open by remember { mutableStateOf(false) }
    IconButton(onClick = { open = true }) {
        Icon(mode.icon(), stringResource(R.string.view_mode))
    }
    DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
        ViewMode.entries.forEach { m ->
            DropdownMenuItem(
                text = { Text(stringResource(m.label())) },
                leadingIcon = { Icon(m.icon(), contentDescription = null) },
                trailingIcon = { if (m == mode) Icon(Icons.Rounded.Check, contentDescription = null) },
                onClick = { settings.setViewMode(m); open = false },
            )
        }
    }
}

private fun ViewMode.icon(): ImageVector = when (this) {
    ViewMode.Grid -> Icons.Rounded.GridView
    ViewMode.List -> Icons.AutoMirrored.Rounded.ViewList
    ViewMode.Gallery -> Icons.Rounded.ViewCarousel
}

private fun ViewMode.label(): Int = when (this) {
    ViewMode.Grid -> R.string.view_grid
    ViewMode.List -> R.string.view_list
    ViewMode.Gallery -> R.string.view_gallery
}
