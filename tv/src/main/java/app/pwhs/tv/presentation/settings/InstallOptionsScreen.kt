package app.pwhs.tv.presentation.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.SurfaceDefaults
import androidx.tv.material3.Switch
import androidx.tv.material3.Text
import app.pwhs.core.data.local.SharedPrefsKeys
import app.pwhs.core.data.local.dataStore
import app.pwhs.core.util.RootShell
import app.pwhs.tv.TvNoScale
import app.pwhs.tv.install.TvShizuku
import app.pwhs.tv.presentation.settings.components.TvSubScreenHeader
import kotlinx.coroutines.launch

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun InstallOptionsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs by context.dataStore.data.collectAsState(initial = null)
    val rootReady by produceState<Boolean?>(initialValue = null) { value = RootShell.isAvailable() }
    val shizukuStatus by produceState(initialValue = TvShizuku.Status.Stopped) {
        value = TvShizuku.status(context)
    }
    val shizukuReady = shizukuStatus == TvShizuku.Status.Ready
    val root = prefs?.let { it[SharedPrefsKeys.TV_ROOT_REPLACE] ?: true } ?: true
    val shizuku = prefs?.let { it[SharedPrefsKeys.TV_SHIZUKU_REPLACE] ?: true } ?: true
    val shizukuSetSource = prefs?.get(SharedPrefsKeys.TV_SHIZUKU_SET_INSTALL_SOURCE) ?: false
    val shizukuSourcePkg = prefs?.get(SharedPrefsKeys.TV_SHIZUKU_INSTALLER_PACKAGE)
        ?.takeIf { it.isNotBlank() } ?: SharedPrefsKeys.DEFAULT_INSTALLER_PACKAGE
    val rootSetSource = prefs?.get(SharedPrefsKeys.TV_ROOT_SET_INSTALL_SOURCE) ?: false
    val rootSourcePkg = prefs?.get(SharedPrefsKeys.TV_ROOT_INSTALLER_PACKAGE)
        ?.takeIf { it.isNotBlank() } ?: SharedPrefsKeys.DEFAULT_INSTALLER_PACKAGE

    var pickerTarget by remember { mutableStateOf<String?>(null) } // "shizuku" or "root"

    val backFocus = remember { FocusRequester() }

    BackHandler(onBack = onBack)
    LaunchedEffect(Unit) { runCatching { backFocus.requestFocus() } }

    fun set(key: androidx.datastore.preferences.core.Preferences.Key<Boolean>, value: Boolean) = scope.launch {
        context.dataStore.updateData { it.toMutablePreferences().apply { this[key] = value } }
    }

    fun setString(key: androidx.datastore.preferences.core.Preferences.Key<String>, value: String) = scope.launch {
        context.dataStore.updateData { it.toMutablePreferences().apply { this[key] = value } }
    }

    pickerTarget?.let { target ->
        val currentPkg = if (target == "shizuku") shizukuSourcePkg else rootSourcePkg
        val key = if (target == "shizuku") {
            SharedPrefsKeys.TV_SHIZUKU_INSTALLER_PACKAGE
        } else {
            SharedPrefsKeys.TV_ROOT_INSTALLER_PACKAGE
        }
        TvInstallSourcePickerDialog(
            currentPackage = currentPkg,
            onSelect = { chosen ->
                setString(key, chosen)
                pickerTarget = null
            },
            onDismiss = { pickerTarget = null },
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 48.dp),
        contentPadding = PaddingValues(top = 32.dp, bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            TvSubScreenHeader(
                title = "Install Options",
                subtitle = "These options are stored separately for Shizuku and Root.",
                onBack = onBack,
                backFocusRequester = backFocus
            )
        }

        item {
            Spacer(Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    "Shizuku",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    if (shizukuReady) "Ready" else "Unavailable — start Shizuku and grant permission first",
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (shizukuReady) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                )
            }
        }
        item { OptionRow("Replace existing", shizuku, shizukuReady) { set(SharedPrefsKeys.TV_SHIZUKU_REPLACE, !shizuku) } }
        item { OptionRow("Allow downgrade", prefs?.get(SharedPrefsKeys.TV_SHIZUKU_DOWNGRADE) ?: false, shizukuReady) { set(SharedPrefsKeys.TV_SHIZUKU_DOWNGRADE, !(prefs?.get(SharedPrefsKeys.TV_SHIZUKU_DOWNGRADE) ?: false)) } }
        item { OptionRow("Grant all requested permissions", prefs?.get(SharedPrefsKeys.TV_SHIZUKU_GRANT) ?: false, shizukuReady) { set(SharedPrefsKeys.TV_SHIZUKU_GRANT, !(prefs?.get(SharedPrefsKeys.TV_SHIZUKU_GRANT) ?: false)) } }
        item { OptionRow("Allow test APKs", prefs?.get(SharedPrefsKeys.TV_SHIZUKU_TEST) ?: false, shizukuReady) { set(SharedPrefsKeys.TV_SHIZUKU_TEST, !(prefs?.get(SharedPrefsKeys.TV_SHIZUKU_TEST) ?: false)) } }
        item { OptionRow("Install for all users", prefs?.get(SharedPrefsKeys.TV_SHIZUKU_ALL_USERS) ?: false, shizukuReady) { set(SharedPrefsKeys.TV_SHIZUKU_ALL_USERS, !(prefs?.get(SharedPrefsKeys.TV_SHIZUKU_ALL_USERS) ?: false)) } }
        item { OptionRow("Set install source (-i)", shizukuSetSource, shizukuReady) { set(SharedPrefsKeys.TV_SHIZUKU_SET_INSTALL_SOURCE, !shizukuSetSource) } }
        if (shizukuSetSource) {
            item {
                SourcePickerRow(
                    label = "Installer source",
                    value = formatSourceLabel(shizukuSourcePkg),
                    enabled = shizukuReady,
                    onClick = { pickerTarget = "shizuku" },
                )
            }
        }

        item {
            Spacer(Modifier.height(12.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    "Root",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    if (rootReady == true) "Ready" else "Unavailable — grant root access first",
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (rootReady == true) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        item { OptionRow("Replace existing", root, rootReady == true) { set(SharedPrefsKeys.TV_ROOT_REPLACE, !root) } }
        item { OptionRow("Allow downgrade", prefs?.get(SharedPrefsKeys.TV_ROOT_DOWNGRADE) ?: false, rootReady == true) { set(SharedPrefsKeys.TV_ROOT_DOWNGRADE, !(prefs?.get(SharedPrefsKeys.TV_ROOT_DOWNGRADE) ?: false)) } }
        item { OptionRow("Grant all requested permissions", prefs?.get(SharedPrefsKeys.TV_ROOT_GRANT) ?: false, rootReady == true) { set(SharedPrefsKeys.TV_ROOT_GRANT, !(prefs?.get(SharedPrefsKeys.TV_ROOT_GRANT) ?: false)) } }
        item { OptionRow("Allow test APKs", prefs?.get(SharedPrefsKeys.TV_ROOT_TEST) ?: false, rootReady == true) { set(SharedPrefsKeys.TV_ROOT_TEST, !(prefs?.get(SharedPrefsKeys.TV_ROOT_TEST) ?: false)) } }
        item { OptionRow("Install for all users", prefs?.get(SharedPrefsKeys.TV_ROOT_ALL_USERS) ?: false, rootReady == true) { set(SharedPrefsKeys.TV_ROOT_ALL_USERS, !(prefs?.get(SharedPrefsKeys.TV_ROOT_ALL_USERS) ?: false)) } }
        item { OptionRow("Set install source (-i)", rootSetSource, rootReady == true) { set(SharedPrefsKeys.TV_ROOT_SET_INSTALL_SOURCE, !rootSetSource) } }
        if (rootSetSource) {
            item {
                SourcePickerRow(
                    label = "Installer source",
                    value = formatSourceLabel(rootSourcePkg),
                    enabled = rootReady == true,
                    onClick = { pickerTarget = "root" },
                )
            }
        }
    }
}

private fun formatSourceLabel(pkg: String): String {
    val presetName = SharedPrefsKeys.INSTALL_SOURCE_PRESETS.firstOrNull { it.second == pkg }?.first
    return if (presetName != null) "$presetName ($pkg)" else pkg
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SourcePickerRow(label: String, value: String, enabled: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth().clip(shape),
        scale = TvNoScale,
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
            focusedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onSurface,
            focusedContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = label, style = MaterialTheme.typography.titleMedium)
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvInstallSourcePickerDialog(
    currentPackage: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var customPkg by remember(currentPackage) { mutableStateOf(currentPackage) }
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { firstFocus.requestFocus() } }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier.widthIn(min = 480.dp, max = 560.dp),
            shape = RoundedCornerShape(24.dp),
            colors = SurfaceDefaults.colors(
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface,
            ),
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Installer Source Package (-i)",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                )
                SharedPrefsKeys.INSTALL_SOURCE_PRESETS.forEachIndexed { idx, (label, pkg) ->
                    val selected = currentPackage == pkg
                    val shape = RoundedCornerShape(12.dp)
                    Surface(
                        onClick = { onSelect(pkg) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (idx == 0) Modifier.focusRequester(firstFocus) else Modifier),
                        scale = TvNoScale,
                        shape = ClickableSurfaceDefaults.shape(shape),
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                            focusedContainerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            focusedContentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(pkg, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                OutlinedTextField(
                    value = customPkg,
                    onValueChange = { customPkg = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = Color.White),
                    label = { Text("Custom package name") },
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = Color.White.copy(alpha = 0.3f),
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedContainerColor = Color(0xFF282F3B),
                        unfocusedContainerColor = Color(0xFF1D222B),
                    ),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    val btnShape = RoundedCornerShape(12.dp)
                    Button(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f).clip(btnShape),
                        shape = ButtonDefaults.shape(btnShape),
                        colors = ButtonDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    ) {
                        Text("Cancel", modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                    }
                    Button(
                        onClick = { onSelect(customPkg.trim().ifBlank { SharedPrefsKeys.DEFAULT_INSTALLER_PACKAGE }) },
                        modifier = Modifier.weight(1f).clip(btnShape),
                        shape = ButtonDefaults.shape(btnShape),
                    ) {
                        Text("Save", modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun OptionRow(label: String, checked: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    val colors = ClickableSurfaceDefaults.colors(
        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
        focusedContainerColor = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
        focusedContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.2f),
        disabledContentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
    )
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape),
        scale = TvNoScale,
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = colors
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium,
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
            )
            Switch(checked = checked, enabled = enabled, onCheckedChange = { onClick() })
        }
    }
}
