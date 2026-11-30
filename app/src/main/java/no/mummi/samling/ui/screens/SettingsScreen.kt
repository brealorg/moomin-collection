package no.mummi.samling.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material3.HorizontalDivider
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItem
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import android.app.Activity
import android.widget.Toast
import no.mummi.samling.data.AppColors
import no.mummi.samling.data.AppLanguage
import no.mummi.samling.data.Appearance
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import no.mummi.samling.sync.InviteCode
import no.mummi.samling.sync.SharingState
import no.mummi.samling.ui.BackupResult
import no.mummi.samling.ui.label
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import no.mummi.samling.R
import no.mummi.samling.data.AiModel
import no.mummi.samling.data.ListPictures
import no.mummi.samling.ui.MummiViewModelFactory
import no.mummi.samling.ui.SettingsViewModel

/** The pages of Settings, each a row on the first page (Android's own Settings work the same way). */
enum class SettingsPage(@androidx.annotation.StringRes val title: Int, val icon: androidx.compose.ui.graphics.vector.ImageVector) {
    Sharing(R.string.settings_page_sharing, Icons.Rounded.Group),
    Appearance(R.string.settings_page_appearance, Icons.Rounded.Palette),
    Backup(R.string.settings_page_backup, Icons.Rounded.Backup),
    Catalog(R.string.settings_page_catalog, Icons.AutoMirrored.Rounded.MenuBook),
    Ai(R.string.settings_page_ai, Icons.Rounded.AutoAwesome),
}

/** The first page: one row per [SettingsPage], with a line saying what is set there now; app updates at the bottom. */
@Composable
fun SettingsScreen(onOpenPage: (SettingsPage) -> Unit) {
    val vm: SettingsViewModel = viewModel(factory = MummiViewModelFactory)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        SettingsPage.entries.forEach { page ->
            ListItem(
                modifier = Modifier.clickable { onOpenPage(page) },
                leadingContent = { Icon(page.icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                headlineContent = { Text(stringResource(page.title)) },
                supportingContent = { Text(pageSummary(vm, page), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
            )
        }
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            UpdateSection(vm.updates)
            VersionLine()
        }
    }
}

@Composable
private fun pageSummary(vm: SettingsViewModel, page: SettingsPage): String {
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    fun date(ms: Long) = java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM, locale).format(java.util.Date(ms))
    return when (page) {
        SettingsPage.Sharing -> {
            val state by vm.sharing.state.collectAsState()
            val name by vm.settings.userName.collectAsState()
            listOfNotNull(
                name?.takeIf { it.isNotBlank() },
                stringResource(
                    when (state) {
                        is SharingState.Active -> R.string.settings_sum_shared
                        SharingState.NotAvailable -> R.string.settings_sum_sharing_unavailable
                        else -> R.string.settings_sum_not_shared
                    }
                ),
            ).joinToString(" · ")
        }
        SettingsPage.Appearance -> {
            val colors by vm.settings.colors.collectAsState()
            val appearance by vm.settings.appearance.collectAsState()
            val language by vm.settings.language.collectAsState()
            listOf(stringResource(colors.label()), stringResource(appearance.label()), stringResource(language.label())).joinToString(" · ")
        }
        SettingsPage.Backup -> {
            val auto by vm.auto.collectAsState()
            when {
                auto.folderName == null -> stringResource(R.string.settings_sum_backup_off)
                auto.failed -> stringResource(R.string.auto_backup_failed)
                auto.lastOkAt > 0 -> stringResource(R.string.settings_sum_backup_last, date(auto.lastOkAt))
                else -> stringResource(R.string.auto_backup_none_yet)
            }
        }
        SettingsPage.Catalog -> {
            val state by vm.catalogUpdate.collectAsState()
            if (state.lastCheck > 0) stringResource(R.string.settings_sum_catalog_checked, date(state.lastCheck))
            else stringResource(R.string.settings_sum_catalog_never)
        }
        SettingsPage.Ai -> {
            val model by vm.settings.model.collectAsState()
            val tick by vm.settings.budgetTick.collectAsState()
            val used = remember(tick) { vm.settings.budget.used }
            stringResource(model.label()) + " · " + stringResource(R.string.settings_limit_used, used)
        }
    }
}

/** One page of Settings. */
@Composable
fun SettingsPageScreen(page: SettingsPage, onOpenTrash: () -> Unit, onOpenReviewTypes: () -> Unit) {
    val vm: SettingsViewModel = viewModel(factory = MummiViewModelFactory)
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        when (page) {
            SettingsPage.Sharing -> {
                NameSection(vm)
                SharingSection(vm)
            }
            SettingsPage.Appearance -> AppearanceSections(vm)
            SettingsPage.Backup -> {
                BackupSection(vm, first = true)
                NavRow(R.string.settings_trash, R.string.settings_trash_hint, onOpenTrash)
            }
            SettingsPage.Catalog -> {
                CatalogUpdateSection(vm, first = true)
                HorizontalDivider()
                NavRow(R.string.settings_review_types, R.string.settings_review_types_hint, onOpenReviewTypes)
            }
            SettingsPage.Ai -> {
                ModelSection(vm)
                LimitSection(vm)
                ApiKeySection(vm)
            }
        }
    }
}

/** A row that opens another screen. */
@Composable
private fun NavRow(title: Int, hint: Int, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(role = Role.Button, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(title), style = MaterialTheme.typography.bodyLarge)
            Text(stringResource(hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null)
    }
}

@Composable
private fun NameSection(vm: SettingsViewModel) {
    val userName by vm.settings.userName.collectAsState()
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        SectionHeader(stringResource(R.string.settings_name_title), divider = false)
        Text(stringResource(R.string.settings_name_help), style = MaterialTheme.typography.bodyMedium)
        OutlinedTextField(
            value = userName.orEmpty(),
            onValueChange = { vm.settings.setUserName(it) },
            label = { Text(stringResource(R.string.settings_name_label)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun AppearanceSections(vm: SettingsViewModel) {
    val language by vm.settings.language.collectAsState()
    val listPictures by vm.settings.listPictures.collectAsState()
    val colors by vm.settings.colors.collectAsState()
    val appearance by vm.settings.appearance.collectAsState()
    val context = LocalContext.current
        SectionHeader(stringResource(R.string.settings_colors_title), divider = false)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppColors.entries.forEach { c ->
                FilterChip(
                    selected = colors == c,
                    onClick = { vm.settings.setColors(c) },
                    label = { Text(stringResource(c.label())) },
                    leadingIcon = c.swatch()?.let { color ->
                        { Box(Modifier.size(16.dp).background(color, CircleShape)) }
                    },
                )
            }
        }
        SectionHeader(stringResource(R.string.settings_appearance_title))
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            Appearance.entries.forEachIndexed { i, a ->
                SegmentedButton(
                    selected = appearance == a,
                    onClick = { vm.settings.setAppearance(a) },
                    shape = SegmentedButtonDefaults.itemShape(i, Appearance.entries.size),
                ) { Text(stringResource(a.label())) }
            }
        }

        SectionHeader(stringResource(R.string.settings_language_title))
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            AppLanguage.entries.forEachIndexed { i, lang ->
                SegmentedButton(
                    selected = language == lang,
                    onClick = {
                        if (language != lang) {
                            vm.settings.setLanguage(lang)
                            (context as? Activity)?.recreate()   // reload strings in the new language
                        }
                    },
                    shape = SegmentedButtonDefaults.itemShape(i, AppLanguage.entries.size),
                ) { Text(stringResource(lang.label())) }
            }
        }

        SectionHeader(stringResource(R.string.settings_pictures_title))
        Text(stringResource(R.string.settings_pictures_help), style = MaterialTheme.typography.bodyMedium)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            ListPictures.entries.forEachIndexed { i, p ->
                SegmentedButton(
                    selected = listPictures == p,
                    onClick = { vm.settings.setListPictures(p) },
                    shape = SegmentedButtonDefaults.itemShape(i, ListPictures.entries.size),
                ) { Text(stringResource(if (p == ListPictures.Own) R.string.pictures_own else R.string.pictures_catalog)) }
            }
        }

}

@Composable
private fun ModelSection(vm: SettingsViewModel) {
    val model by vm.settings.model.collectAsState()
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        SectionHeader(stringResource(R.string.settings_model_title), divider = false)
        Text(stringResource(R.string.settings_model_help), style = MaterialTheme.typography.bodyMedium)
        Column(Modifier.selectableGroup()) {
            AiModel.entries.forEach { m ->
                ListItem(
                    modifier = Modifier.selectable(selected = model == m, role = Role.RadioButton) { vm.settings.setModel(m) },
                    leadingContent = { RadioButton(selected = model == m, onClick = null) },
                    headlineContent = { Text(stringResource(m.label())) },
                    supportingContent = { Text(stringResource(m.hint())) },
                )
            }
        }
        val rec by vm.recognition.collectAsState()
        if (rec.total > 0) {
            Text(
                stringResource(R.string.recognition_stats, rec.first, rec.total, rec.other, rec.none),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** The Claude API key: the app has one built in, so this is only for using your own. */
@Composable
private fun ApiKeySection(vm: SettingsViewModel) {
    val hasKey by vm.settings.hasKey.collectAsState()
    val hasOwnKey by vm.settings.hasOwnKey.collectAsState()
    val keyHint by vm.settings.keyHint.collectAsState()
    var key by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf(false) }
    val context = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        SectionHeader(stringResource(R.string.settings_key_title))
        Text(stringResource(R.string.settings_key_help), style = MaterialTheme.typography.bodyMedium)

        if (!hasOwnKey && vm.settings.hasBuiltInKey && !editing) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                    Column {
                        Text(stringResource(R.string.settings_key_builtin), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.settings_key_builtin_hint), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            OutlinedButton(onClick = { editing = true }) { Text(stringResource(R.string.settings_key_use_own)) }
        } else if (hasOwnKey && !editing) {
            // Clear confirmation that a key is stored.
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                    Column {
                        Text(
                            stringResource(if (vm.settings.hasBuiltInKey) R.string.settings_key_own_in_use else R.string.settings_key_saved),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        keyHint?.let {
                            Text(stringResource(R.string.settings_key_hint, it), style = MaterialTheme.typography.bodyMedium)
                        }
                        if (vm.settings.hasBuiltInKey) {
                            Text(stringResource(R.string.settings_key_own_hint), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = { editing = true }) { Text(stringResource(R.string.settings_key_change)) }
                OutlinedButton(onClick = { vm.settings.setApiKey(null) }) {
                    Text(stringResource(if (vm.settings.hasBuiltInKey) R.string.settings_key_use_builtin else R.string.settings_key_remove))
                }
            }
        } else {
            if (!hasKey) {
                Text(
                    stringResource(R.string.settings_key_missing),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            val looksOff = key.isNotBlank() && !key.trim().startsWith("sk-ant-")
            OutlinedTextField(
                value = key,
                onValueChange = { key = it },
                label = { Text(stringResource(R.string.settings_key_field)) },
                singleLine = true,
                isError = looksOff,
                supportingText = if (looksOff) ({ Text(stringResource(R.string.settings_key_format)) }) else null,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = {
                        vm.settings.setApiKey(key)
                        key = ""
                        editing = false
                        Toast.makeText(context, R.string.settings_key_saved_toast, Toast.LENGTH_SHORT).show()
                    },
                    enabled = key.isNotBlank(),
                ) { Text(stringResource(R.string.action_save)) }
                if (hasKey) {
                    OutlinedButton(onClick = { key = ""; editing = false }) { Text(stringResource(R.string.action_cancel)) }
                }
            }
        }

    }
}

/** The weekly look at Moomin Arabia's shop: when it last ran, what it found, and a button to look now. */
@Composable
private fun CatalogUpdateSection(vm: no.mummi.samling.ui.SettingsViewModel, first: Boolean = false) {
    val state by vm.catalogUpdate.collectAsState()
    SectionHeader(stringResource(R.string.catalog_updates_title), divider = !first)
    Text(stringResource(R.string.catalog_updates_help), style = MaterialTheme.typography.bodyMedium)
    when {
        state.checking -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            androidx.compose.material3.CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            Text(stringResource(R.string.catalog_updates_checking))
        }
        state.lastCheck > 0 -> {
            // in the app's language (chosen in Settings), not the phone's
            val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
            val date = java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM, locale).format(java.util.Date(state.lastCheck))
            Text(
                stringResource(R.string.catalog_updates_last, date) + " · " + when {
                    state.error != null -> stringResource(R.string.catalog_updates_failed)
                    state.lastAdded.isEmpty() -> stringResource(R.string.catalog_updates_none)
                    else -> stringResource(R.string.catalog_updates_found, state.lastAdded.joinToString(", "))
                },
                style = MaterialTheme.typography.bodyMedium,
                color = if (state.error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            state.error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
    if (!state.checking) OutlinedButton(onClick = { vm.checkCatalogNow() }) { Text(stringResource(R.string.catalog_updates_check)) }
}

private fun AppColors.label(): Int = when (this) {
    AppColors.Dynamic -> R.string.colors_dynamic
    AppColors.MoominBlue -> R.string.colors_blue
    AppColors.MoominGreen -> R.string.colors_green
    AppColors.MoominRose -> R.string.colors_rose
}

/** The primary colour of a fixed palette, shown as a dot on its chip. */
private fun AppColors.swatch(): androidx.compose.ui.graphics.Color? = when (this) {
    AppColors.Dynamic -> null
    AppColors.MoominBlue -> no.mummi.samling.ui.theme.Palettes.MoominBlueLight.primary
    AppColors.MoominGreen -> no.mummi.samling.ui.theme.Palettes.MoominGreenLight.primary
    AppColors.MoominRose -> no.mummi.samling.ui.theme.Palettes.MoominRoseLight.primary
}

private fun Appearance.label(): Int = when (this) {
    Appearance.System -> R.string.appearance_system
    Appearance.Light -> R.string.appearance_light
    Appearance.Dark -> R.string.appearance_dark
}

private fun AppLanguage.label(): Int = when (this) {
    AppLanguage.English -> R.string.language_english
    AppLanguage.Norwegian -> R.string.language_norwegian
}

private fun AiModel.hint(): Int = when (this) {
    AiModel.Haiku -> R.string.model_haiku_hint
    AiModel.Sonnet -> R.string.model_sonnet_hint
    AiModel.Opus -> R.string.model_opus_hint
}

private fun AiModel.label(): Int = when (this) {
    AiModel.Haiku -> R.string.model_haiku
    AiModel.Sonnet -> R.string.model_sonnet
    AiModel.Opus -> R.string.model_opus
}

@Composable
private fun BackupSection(vm: SettingsViewModel, first: Boolean = false) {
    val context = LocalContext.current
    val resources = androidx.compose.ui.platform.LocalResources.current
    val busy by vm.busy.collectAsState()
    val result by vm.result.collectAsState()
    val resolver = context.contentResolver
    val stamp = remember { java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date()) }
    val headers = listOf(
        R.string.field_name, R.string.csv_status, R.string.field_category, R.string.field_year, R.string.field_series,
        R.string.field_season, R.string.field_designer, R.string.field_motif_source, R.string.field_condition,
        R.string.field_original_box, R.string.field_original_sticker, R.string.field_hang_tag, R.string.field_sealed, R.string.field_set_contents, R.string.field_purchase_price, R.string.field_own_value, R.string.csv_estimate_low,
        R.string.csv_estimate_high, R.string.csv_estimate_date, R.string.field_note, R.string.csv_catalog_id,
    ).map { resources.getString(it) }

    val exportZip = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) vm.exportZip(resolver, uri)
    }
    val exportCsv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) vm.exportCsv(
            resolver, uri, headers,
            no.mummi.samling.data.CsvText(
                status = { resources.getString(if (it == no.mummi.samling.data.Status.Samling) R.string.csv_status_collection else R.string.csv_status_wishlist) },
                category = { resources.getString(it.label) },
                season = { resources.getString(it.label) },
                condition = { resources.getString(it.label) },
                yes = resources.getString(R.string.stamp_yes),
            ),
        )
    }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.restore(resolver, uri)
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionHeader(stringResource(R.string.backup_title), divider = !first)
        Text(stringResource(R.string.backup_help), style = MaterialTheme.typography.bodyMedium)
        Button(onClick = { exportZip.launch("moomin-collection-$stamp.zip") }, enabled = !busy) {
            Text(stringResource(R.string.backup_export))
        }
        OutlinedButton(onClick = { restore.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) }, enabled = !busy) {
            Text(stringResource(R.string.backup_restore))
        }
        OutlinedButton(onClick = { exportCsv.launch("moomin-collection-$stamp.csv") }, enabled = !busy) {
            Text(stringResource(R.string.backup_csv))
        }
        if (busy) androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth())

        // A backup that makes itself, to a folder outside the app (so it survives an uninstall).
        val auto by vm.auto.collectAsState()
        val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri != null) vm.chooseBackupFolder(uri)
        }
        Text(stringResource(R.string.auto_backup_title), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
        Text(stringResource(R.string.auto_backup_help), style = MaterialTheme.typography.bodyMedium)
        if (auto.folderName == null) {
            Button(onClick = { pickFolder.launch(null) }) { Text(stringResource(R.string.auto_backup_choose)) }
        } else {
            val date = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT, androidx.compose.ui.platform.LocalConfiguration.current.locales[0])
            Text(stringResource(R.string.auto_backup_folder, auto.folderName!!), style = MaterialTheme.typography.bodyMedium)
            Text(
                when {
                    auto.failed -> stringResource(R.string.auto_backup_failed)
                    auto.lastOkAt > 0 -> stringResource(R.string.auto_backup_last, date.format(java.util.Date(auto.lastOkAt)))
                    else -> stringResource(R.string.auto_backup_none_yet)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = if (auto.failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { vm.backupNow() }) { Text(stringResource(R.string.auto_backup_now)) }
                OutlinedButton(onClick = { pickFolder.launch(null) }) { Text(stringResource(R.string.auto_backup_change)) }
                TextButton(onClick = { vm.turnOffAutoBackup() }) { Text(stringResource(R.string.auto_backup_off)) }
            }
        }
    }

    result?.let { r ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { vm.dismissResult() },
            title = { Text(stringResource(if (r is BackupResult.Failed) R.string.backup_failed_title else R.string.backup_done_title)) },
            text = {
                Text(
                    when (r) {
                        is BackupResult.Exported -> stringResource(R.string.backup_exported, r.items, r.photos)
                        BackupResult.CsvExported -> stringResource(R.string.backup_csv_done)
                        is BackupResult.Restored -> stringResource(R.string.backup_restored, r.added, r.updated, r.unchanged, r.photos)
                        is BackupResult.Failed -> stringResource(R.string.backup_failed_text)
                    }
                )
            },
            confirmButton = { androidx.compose.material3.TextButton(onClick = { vm.dismissResult() }) { Text(stringResource(R.string.action_ok)) } },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LimitSection(vm: SettingsViewModel) {
    val tick by vm.settings.budgetTick.collectAsState()
    val budget = vm.settings.budget
    // Re-read whenever the stored numbers change.
    val limit = remember(tick) { budget.limit }
    val used = remember(tick) { budget.used }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionHeader(stringResource(R.string.settings_limit_title))
        Text(stringResource(R.string.settings_limit_help), style = MaterialTheme.typography.bodyMedium)
        val limits = listOf(25, 100, 250, 0)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            limits.forEachIndexed { i, v ->
                SegmentedButton(
                    selected = limit == v,
                    onClick = { budget.limit = v },
                    shape = SegmentedButtonDefaults.itemShape(i, limits.size),
                ) { Text(if (v == 0) stringResource(R.string.limit_none) else v.toString()) }
            }
        }
        Text(stringResource(R.string.settings_limit_used, used), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun versionText(): String {
    val context = LocalContext.current
    return remember {
        runCatching {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            val code = if (android.os.Build.VERSION.SDK_INT >= 28) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()
            "${info.versionName} ($code)"
        }.getOrDefault("?")
    }
}

@Composable
private fun VersionLine() {
    Text(stringResource(R.string.settings_version, versionText()), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun SharingSection(vm: SettingsViewModel) {
    val context = LocalContext.current
    val resources = androidx.compose.ui.platform.LocalResources.current
    val state by vm.sharing.state.collectAsState()
    val lastActivity by vm.sharing.lastActivity.collectAsState()
    var code by remember { mutableStateOf("") }
    var codeError by remember { mutableStateOf(false) }
    var scanError by remember { mutableStateOf(false) }
    var scanUnavailable by remember { mutableStateOf(false) }
    val codeFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    var confirmStop by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionHeader(stringResource(R.string.sharing_title))
        when (val st = state) {
            SharingState.NotAvailable ->
                Text(stringResource(R.string.sharing_not_available), style = MaterialTheme.typography.bodyMedium)
            SharingState.Off -> {
                Text(stringResource(R.string.sharing_help), style = MaterialTheme.typography.bodyMedium)
                Button(onClick = { vm.sharing.create() }) { Text(stringResource(R.string.sharing_start)) }
                OutlinedButton(onClick = {
                    scanError = false; scanUnavailable = false
                    val options = com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions.Builder()
                        .setBarcodeFormats(com.google.mlkit.vision.barcode.common.Barcode.FORMAT_QR_CODE)
                        .build()
                    com.google.mlkit.vision.codescanner.GmsBarcodeScanning.getClient(context, options).startScan()
                        .addOnSuccessListener { b -> scanError = !vm.sharing.join(b.rawValue.orEmpty()) }
                        // The scanner runs in Google Play services: without its camera permission (or without Play
                        // services) it fails. Point to the code field instead of leaving a dead end.
                        .addOnFailureListener { e ->
                            android.util.Log.w("Sharing", "QR scanner failed", e)
                            scanUnavailable = true
                            runCatching { codeFocus.requestFocus() }
                        }
                }) { Text(stringResource(R.string.sharing_scan)) }
                if (scanError) Text(stringResource(R.string.sharing_scan_invalid), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                if (scanUnavailable) Text(stringResource(R.string.sharing_scan_unavailable), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it; codeError = false },
                    label = { Text(stringResource(R.string.sharing_code_field)) },
                    isError = codeError,
                    supportingText = if (codeError) ({ Text(stringResource(R.string.sharing_code_invalid)) }) else null,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().focusRequester(codeFocus),
                )
                OutlinedButton(onClick = { codeError = !vm.sharing.join(code) }, enabled = code.isNotBlank()) {
                    Text(stringResource(R.string.sharing_join))
                }
            }
            is SharingState.Connecting -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                androidx.compose.material3.CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                Text(stringResource(R.string.sharing_connecting))
            }
            is SharingState.Active -> {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(stringResource(R.string.sharing_active), style = MaterialTheme.typography.titleMedium)
                }
                Text(stringResource(R.string.sharing_code_help), style = MaterialTheme.typography.bodyMedium)
                QrCode(st.code, Modifier.align(Alignment.CenterHorizontally))
                Text(stringResource(R.string.sharing_qr_help), style = MaterialTheme.typography.bodySmall)
                androidx.compose.foundation.text.selection.SelectionContainer {
                    Text(InviteCode.format(st.code), style = MaterialTheme.typography.titleMedium, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(android.content.Intent.EXTRA_TEXT, resources.getString(R.string.sharing_invite_text, InviteCode.format(st.code)))
                        }
                        context.startActivity(android.content.Intent.createChooser(send, resources.getString(R.string.sharing_title)))
                    }) { Text(stringResource(R.string.sharing_share_code)) }
                    OutlinedButton(onClick = { confirmStop = true }) { Text(stringResource(R.string.sharing_stop)) }
                }
                Text(
                    if (lastActivity > 0) stringResource(
                        R.string.sharing_last_update,
                        java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT, androidx.compose.ui.platform.LocalConfiguration.current.locales[0]).format(java.util.Date(lastActivity)),
                    ) else stringResource(R.string.sharing_waiting),
                    style = MaterialTheme.typography.labelSmall,
                )
            }
            is SharingState.Failed -> {
                Text(stringResource(R.string.sharing_failed), color = MaterialTheme.colorScheme.error)
                Text(st.message, style = MaterialTheme.typography.labelSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    st.code?.let { c -> Button(onClick = { vm.sharing.join(c) }) { Text(stringResource(R.string.action_try_again)) } }
                    OutlinedButton(onClick = { vm.sharing.leave() }) { Text(stringResource(R.string.sharing_stop)) }
                }
            }
        }
    }

    if (confirmStop) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmStop = false },
            title = { Text(stringResource(R.string.sharing_stop_title)) },
            text = { Text(stringResource(R.string.sharing_stop_text)) },
            confirmButton = { androidx.compose.material3.TextButton(onClick = { confirmStop = false; vm.sharing.leave() }) { Text(stringResource(R.string.sharing_stop)) } },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { confirmStop = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}
