package app.pwhs.universalinstaller.presentation.sync.quickdrop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.presentation.composable.AppModalBottomSheet

/**
 * Focused ModalBottomSheet for entering a 6-digit Quick Drop PIN to receive & install an APK.
 * Automatically detects a 6-digit PIN in the clipboard and offers a 1-tap paste chip.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickDropPinSheet(
    uiState: QuickDropUiState,
    onPinInputChanged: (String) -> Unit,
    onResolvePin: () -> Unit,
    onDownloadAndInstall: () -> Unit,
    onClearResolved: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val clipboard = LocalClipboardManager.current
    val clipboardPin = remember {
        val text = clipboard.getText()?.text?.trim().orEmpty()
        val digits = text.filter { it.isDigit() }
        if (digits.length == 6 && text.length <= 10) digits else null
    }

    AppModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        dragHandle = { BottomSheetDefaults.DragHandle() },
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (clipboardPin != null && uiState.pinInput != clipboardPin && uiState.resolvedDrop == null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FilledTonalButton(
                        onClick = {
                            onPinInputChanged(clipboardPin)
                            onResolvePin()
                        },
                        shape = CircleShape,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentPaste,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(
                                R.string.quick_drop_paste_clipboard_pin,
                                formatPinDisplay(clipboardPin),
                            ),
                        )
                    }
                }
            }

            QuickDropReceiveCard(
                uiState = uiState,
                onPinInputChanged = onPinInputChanged,
                onResolvePin = onResolvePin,
                onDownloadAndInstall = onDownloadAndInstall,
                onClearResolved = onClearResolved,
            )
        }
    }
}
