package app.pwhs.universalinstaller.wearos.presentation.manage

import android.util.Patterns
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.AlertDialog
import androidx.wear.compose.material3.AlertDialogDefaults
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import app.pwhs.core.R as CoreR
import app.pwhs.core.domain.InstalledApp
import app.pwhs.core.network.apkmirror.ApkMirrorSubmitState
import app.pwhs.universalinstaller.wearos.R

private val WearApkMirrorOrange = Color(0xFFFF8B14)

/** Compact Wear OS action picker when tapping an installed app. */
@Composable
fun WearAppActionDialog(
    app: InstalledApp?,
    showApkMirrorAction: Boolean,
    onDismiss: () -> Unit,
    onExtractApk: (InstalledApp) -> Unit,
    onSubmitApkMirror: (InstalledApp) -> Unit,
    onOpenAppInfo: (InstalledApp) -> Unit,
) {
    AlertDialog(
        visible = app != null,
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = app?.appName.orEmpty(),
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        },
        text = {
            if (app != null) {
                Text(
                    text = "v${app.versionName}",
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
    ) {
        if (app != null && showApkMirrorAction) {
            item {
                Button(
                    onClick = {
                        onDismiss()
                        onSubmitApkMirror(app)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = WearApkMirrorOrange,
                        contentColor = Color.White,
                    ),
                    icon = {
                        Image(
                            painter = painterResource(CoreR.drawable.ic_apkmirror),
                            contentDescription = null,
                            modifier = Modifier
                                .size(20.dp)
                                .clip(RoundedCornerShape(4.dp)),
                        )
                    },
                    label = {
                        Text(
                            text = stringResource(R.string.apkmirror_submit_action),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                )
            }
        }
        if (app != null) {
            item {
                FilledTonalButton(
                    onClick = {
                        onDismiss()
                        onExtractApk(app)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = {
                        Text(
                            text = stringResource(R.string.manage_extract_apk),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                )
            }
            item {
                FilledTonalButton(
                    onClick = {
                        onDismiss()
                        onOpenAppInfo(app)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = {
                        Text(
                            text = stringResource(R.string.manage_app_info),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                )
            }
        }
        item {
            Spacer(Modifier.height(4.dp))
        }
    }
}

/** Wear OS progress, contributor form & result dialog for APKMirror submission. */
@Composable
fun WearApkMirrorDialog(
    state: ApkMirrorSubmitState,
    initialFullName: String,
    initialEmail: String,
    onConfirmUpload: (fullName: String, email: String, changes: String) -> Unit,
    onCancel: () -> Unit,
    onDismiss: () -> Unit,
) {
    val isInProgress = state is ApkMirrorSubmitState.Preparing ||
        state is ApkMirrorSubmitState.Checking ||
        state is ApkMirrorSubmitState.Uploading
    val isForm = state is ApkMirrorSubmitState.ReadyToSubmit

    var fullName by remember(initialFullName, isForm) { mutableStateOf(initialFullName) }
    var email by remember(initialEmail, isForm) { mutableStateOf(initialEmail) }
    var changes by remember(isForm) { mutableStateOf("") }

    val isEmailValid = remember(email) {
        val trimmed = email.trim()
        trimmed.isNotEmpty() && Patterns.EMAIL_ADDRESS.matcher(trimmed).matches()
    }
    val canConfirm = fullName.isNotBlank() && isEmailValid

    val appName = when (state) {
        is ApkMirrorSubmitState.Preparing -> state.appName
        is ApkMirrorSubmitState.Checking -> state.appName
        is ApkMirrorSubmitState.ReadyToSubmit -> state.appName
        is ApkMirrorSubmitState.Uploading -> state.appName
        is ApkMirrorSubmitState.Success -> state.appName
        is ApkMirrorSubmitState.AlreadyExists -> state.appName
        is ApkMirrorSubmitState.NotUploadable -> state.appName
        is ApkMirrorSubmitState.Error -> state.appName
        ApkMirrorSubmitState.Idle -> ""
    }

    if (isForm) {
        AlertDialog(
            visible = true,
            onDismissRequest = onCancel,
            icon = {
                Image(
                    painter = painterResource(CoreR.drawable.ic_apkmirror),
                    contentDescription = null,
                    modifier = Modifier
                        .size(26.dp)
                        .clip(RoundedCornerShape(6.dp)),
                )
            },
            title = {
                Text(
                    text = appName.ifBlank { stringResource(R.string.apkmirror_submit_action) },
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            },
        ) {
            item {
                WearFormInput(
                    value = fullName,
                    onValueChange = { fullName = it },
                    placeholder = stringResource(R.string.apkmirror_field_fullname),
                )
            }
            item {
                WearFormInput(
                    value = email,
                    onValueChange = { email = it },
                    placeholder = stringResource(R.string.apkmirror_field_email),
                    keyboardType = KeyboardType.Email,
                    isError = email.isNotBlank() && !isEmailValid,
                )
            }
            item {
                WearFormInput(
                    value = changes,
                    onValueChange = { changes = it },
                    placeholder = stringResource(R.string.apkmirror_field_changes),
                    imeAction = ImeAction.Done,
                )
            }
            item {
                Button(
                    onClick = { onConfirmUpload(fullName, email, changes) },
                    enabled = canConfirm,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = WearApkMirrorOrange,
                        contentColor = Color.White,
                    ),
                    label = {
                        Text(
                            text = stringResource(R.string.apkmirror_upload_btn),
                            maxLines = 1,
                        )
                    },
                )
            }
            item {
                FilledTonalButton(
                    onClick = onCancel,
                    modifier = Modifier.fillMaxWidth(),
                    label = {
                        Text(text = stringResource(R.string.cancel), maxLines = 1)
                    },
                )
            }
        }
        return
    }

    val statusText = when (state) {
        is ApkMirrorSubmitState.Preparing -> stringResource(R.string.apkmirror_preparing)
        is ApkMirrorSubmitState.Checking -> stringResource(R.string.apkmirror_checking)
        is ApkMirrorSubmitState.ReadyToSubmit -> stringResource(R.string.apkmirror_checking)
        is ApkMirrorSubmitState.Uploading -> if (state.isProcessing) {
            stringResource(R.string.apkmirror_processing)
        } else {
            stringResource(R.string.apkmirror_uploading, state.progressPercent)
        }
        is ApkMirrorSubmitState.Success -> stringResource(R.string.apkmirror_success)
        is ApkMirrorSubmitState.AlreadyExists -> stringResource(R.string.apkmirror_already_exists)
        is ApkMirrorSubmitState.NotUploadable -> state.reason
        is ApkMirrorSubmitState.Error -> state.message
        ApkMirrorSubmitState.Idle -> ""
    }

    AlertDialog(
        visible = state !is ApkMirrorSubmitState.Idle,
        onDismissRequest = { if (isInProgress) onCancel() else onDismiss() },
        icon = {
            Image(
                painter = painterResource(CoreR.drawable.ic_apkmirror),
                contentDescription = null,
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(6.dp)),
            )
        },
        title = {
            Text(
                text = appName.ifBlank { stringResource(R.string.apkmirror_submit_action) },
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        },
        text = {
            Text(
                text = statusText,
                textAlign = TextAlign.Center,
            )
        },
        edgeButton = {
            AlertDialogDefaults.EdgeButton(
                onClick = { if (isInProgress) onCancel() else onDismiss() },
            ) {
                Text(
                    text = stringResource(
                        if (isInProgress) R.string.cancel else R.string.apkmirror_done
                    )
                )
            }
        },
    )
}

@Composable
private fun WearFormInput(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Next,
    isError: Boolean = false,
) {
    val borderColor = if (isError) {
        MaterialTheme.colorScheme.error
    } else {
        WearApkMirrorOrange.copy(alpha = 0.55f)
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(12.dp),
            )
            .border(width = 1.dp, color = borderColor, shape = RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        if (value.isEmpty()) {
            Text(
                text = placeholder,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = TextStyle(color = Color.White, fontSize = 13.sp),
            cursorBrush = SolidColor(WearApkMirrorOrange),
            keyboardOptions = KeyboardOptions(
                keyboardType = keyboardType,
                imeAction = imeAction,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
fun WearExtractDialog(
    state: WearExtractState,
    onDismiss: () -> Unit,
) {
    val isRunning = state is WearExtractState.Running
    val title = when (state) {
        is WearExtractState.Running -> state.appName
        is WearExtractState.Done -> state.appName
        is WearExtractState.Error -> state.appName
        WearExtractState.Idle -> ""
    }
    val message = when (state) {
        is WearExtractState.Running -> stringResource(R.string.manage_extracting, state.progressPct)
        is WearExtractState.Done -> stringResource(R.string.manage_extract_done)
        is WearExtractState.Error -> state.message
        WearExtractState.Idle -> ""
    }

    AlertDialog(
        visible = state !is WearExtractState.Idle,
        onDismissRequest = { if (!isRunning) onDismiss() },
        title = {
            Text(
                text = title,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        },
        text = {
            Text(
                text = message,
                textAlign = TextAlign.Center,
            )
        },
        edgeButton = {
            if (!isRunning) {
                AlertDialogDefaults.EdgeButton(onClick = onDismiss) {
                    Text(stringResource(R.string.apkmirror_done))
                }
            }
        },
    )
}
