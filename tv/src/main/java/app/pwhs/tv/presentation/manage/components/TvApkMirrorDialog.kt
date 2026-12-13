package app.pwhs.tv.presentation.manage.components

import android.text.format.Formatter
import android.util.Patterns
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.SurfaceDefaults
import androidx.tv.material3.Text
import app.pwhs.core.R as CoreR
import app.pwhs.core.network.apkmirror.ApkMirrorSubmitState
import app.pwhs.tv.R

internal val ApkMirrorOrange = Color(0xFFFF8B14)

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TvApkMirrorDialog(
    state: ApkMirrorSubmitState,
    initialFullName: String,
    initialEmail: String,
    onConfirmUpload: (fullName: String, email: String, changes: String) -> Unit,
    onCancel: () -> Unit,
    onDismiss: () -> Unit,
) {
    if (state is ApkMirrorSubmitState.Idle) return

    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val primaryFocus = remember { FocusRequester() }
    val nameFocus = remember { FocusRequester() }
    val emailFocus = remember { FocusRequester() }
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

    LaunchedEffect(state::class) {
        runCatching {
            when {
                isForm && initialFullName.isBlank() -> nameFocus.requestFocus()
                isForm && initialEmail.isBlank() -> emailFocus.requestFocus()
                else -> primaryFocus.requestFocus()
            }
        }
    }

    Dialog(
        onDismissRequest = { if (isInProgress) onCancel() else onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier.widthIn(min = 480.dp, max = 580.dp),
            shape = RoundedCornerShape(28.dp),
            colors = SurfaceDefaults.colors(
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface,
            ),
        ) {
            Column(
                modifier = Modifier
                    .padding(28.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Image(
                        painter = painterResource(CoreR.drawable.ic_apkmirror),
                        contentDescription = null,
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp)),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.tv_apkmirror_title),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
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
                        if (appName.isNotBlank()) {
                            Text(
                                text = appName,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                Spacer(Modifier.height(18.dp))

                when (state) {
                    is ApkMirrorSubmitState.Preparing -> {
                        Text(
                            text = stringResource(R.string.tv_apkmirror_preparing),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.height(14.dp))
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                            color = ApkMirrorOrange,
                        )
                    }

                    is ApkMirrorSubmitState.Checking -> {
                        val sizeText = Formatter.formatShortFileSize(context, state.totalBytes)
                        Text(
                            text = stringResource(R.string.tv_apkmirror_checking, state.fileCount, sizeText),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.height(14.dp))
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                            color = ApkMirrorOrange,
                        )
                    }

                    is ApkMirrorSubmitState.ReadyToSubmit -> {
                        val sizeText = Formatter.formatShortFileSize(context, state.totalBytes)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFF4CAF50).copy(alpha = 0.14f))
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = Color(0xFF4CAF50),
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = stringResource(R.string.tv_apkmirror_ready_badge, state.fileCount, sizeText),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }

                        Spacer(Modifier.height(14.dp))

                        TvFormTextField(
                            value = fullName,
                            onValueChange = { fullName = it },
                            label = stringResource(R.string.tv_apkmirror_field_fullname),
                            placeholder = stringResource(R.string.tv_apkmirror_field_fullname_hint),
                            imeAction = ImeAction.Next,
                            onImeAction = { focusManager.moveFocus(FocusDirection.Down) },
                            modifier = Modifier.focusRequester(nameFocus),
                        )

                        Spacer(Modifier.height(10.dp))

                        TvFormTextField(
                            value = email,
                            onValueChange = { email = it },
                            label = stringResource(R.string.tv_apkmirror_field_email),
                            placeholder = stringResource(R.string.tv_apkmirror_field_email_hint),
                            keyboardType = KeyboardType.Email,
                            imeAction = ImeAction.Next,
                            onImeAction = { focusManager.moveFocus(FocusDirection.Down) },
                            isError = email.isNotBlank() && !isEmailValid,
                            errorText = if (email.isNotBlank() && !isEmailValid) {
                                stringResource(R.string.tv_apkmirror_invalid_email)
                            } else null,
                            modifier = Modifier.focusRequester(emailFocus),
                        )

                        Spacer(Modifier.height(10.dp))

                        TvFormTextField(
                            value = changes,
                            onValueChange = { changes = it },
                            label = stringResource(R.string.tv_apkmirror_field_changes),
                            placeholder = stringResource(R.string.tv_apkmirror_field_changes_hint),
                            imeAction = ImeAction.Done,
                            onImeAction = { runCatching { primaryFocus.requestFocus() } },
                        )
                    }

                    is ApkMirrorSubmitState.Uploading -> {
                        if (state.isProcessing) {
                            Text(
                                text = stringResource(R.string.tv_apkmirror_processing),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Spacer(Modifier.height(14.dp))
                            LinearProgressIndicator(
                                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                                color = ApkMirrorOrange,
                            )
                        } else {
                            val sent = Formatter.formatShortFileSize(context, state.bytesSent)
                            val total = Formatter.formatShortFileSize(context, state.totalBytes)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(R.string.tv_apkmirror_uploading, state.progressPercent),
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "$sent / $total",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(Modifier.height(12.dp))
                            LinearProgressIndicator(
                                progress = { state.progressFraction },
                                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                                color = ApkMirrorOrange,
                            )
                        }
                    }

                    is ApkMirrorSubmitState.Success -> {
                        StatusMessageRow(
                            icon = Icons.Rounded.CheckCircle,
                            tint = Color(0xFF4CAF50),
                            message = stringResource(R.string.tv_apkmirror_success_msg),
                        )
                    }

                    is ApkMirrorSubmitState.AlreadyExists -> {
                        StatusMessageRow(
                            icon = Icons.Rounded.Info,
                            tint = MaterialTheme.colorScheme.primary,
                            message = stringResource(R.string.tv_apkmirror_already_exists),
                        )
                    }

                    is ApkMirrorSubmitState.NotUploadable -> {
                        StatusMessageRow(
                            icon = Icons.Rounded.Info,
                            tint = ApkMirrorOrange,
                            message = state.reason,
                        )
                    }

                    is ApkMirrorSubmitState.Error -> {
                        StatusMessageRow(
                            icon = Icons.Rounded.ErrorOutline,
                            tint = MaterialTheme.colorScheme.error,
                            message = state.message,
                        )
                    }

                    ApkMirrorSubmitState.Idle -> Unit
                }

                Spacer(Modifier.height(22.dp))

                val btnShape = RoundedCornerShape(14.dp)
                if (isForm) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Button(
                            onClick = onCancel,
                            modifier = Modifier.weight(1f).clip(btnShape),
                            shape = ButtonDefaults.shape(btnShape),
                            colors = ButtonDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        ) {
                            Text(
                                text = stringResource(R.string.tv_dialog_btn_cancel),
                                modifier = Modifier.fillMaxWidth(),
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                        Button(
                            onClick = { onConfirmUpload(fullName, email, changes) },
                            enabled = canConfirm,
                            modifier = Modifier
                                .weight(1.3f)
                                .clip(btnShape)
                                .focusRequester(primaryFocus),
                            shape = ButtonDefaults.shape(btnShape),
                            colors = ButtonDefaults.colors(
                                containerColor = ApkMirrorOrange,
                                contentColor = Color.White,
                                focusedContainerColor = ApkMirrorOrange,
                                focusedContentColor = Color.White,
                            ),
                        ) {
                            Text(
                                text = stringResource(R.string.tv_apkmirror_upload_btn),
                                modifier = Modifier.fillMaxWidth(),
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                } else {
                    Button(
                        onClick = { if (isInProgress) onCancel() else onDismiss() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(btnShape)
                            .focusRequester(primaryFocus),
                        shape = ButtonDefaults.shape(btnShape),
                        colors = if (isInProgress) {
                            ButtonDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                        } else {
                            ButtonDefaults.colors(
                                containerColor = ApkMirrorOrange,
                                contentColor = Color.White,
                                focusedContainerColor = ApkMirrorOrange,
                                focusedContentColor = Color.White,
                            )
                        },
                    ) {
                        Text(
                            text = stringResource(
                                if (isInProgress) R.string.tv_dialog_btn_cancel else R.string.tv_dialog_btn_done
                            ),
                            modifier = Modifier.fillMaxWidth(),
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TvFormTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    modifier: Modifier = Modifier,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Next,
    onImeAction: () -> Unit = {},
    isError: Boolean = false,
    errorText: String? = null,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = modifier.fillMaxWidth(),
            singleLine = true,
            isError = isError,
            textStyle = MaterialTheme.typography.bodyLarge.copy(
                color = Color.White,
                fontWeight = FontWeight.Medium,
            ),
            label = { Text(label, style = MaterialTheme.typography.bodyMedium) },
            placeholder = {
                Text(
                    text = placeholder,
                    style = MaterialTheme.typography.bodyLarge,
                    color = Color.White.copy(alpha = 0.45f),
                )
            },
            keyboardOptions = KeyboardOptions(
                keyboardType = keyboardType,
                imeAction = imeAction,
            ),
            keyboardActions = KeyboardActions(
                onNext = { onImeAction() },
                onDone = { onImeAction() },
            ),
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = ApkMirrorOrange,
                unfocusedBorderColor = Color.White.copy(alpha = 0.30f),
                focusedLabelColor = ApkMirrorOrange,
                unfocusedLabelColor = Color.White.copy(alpha = 0.72f),
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White,
                cursorColor = ApkMirrorOrange,
                focusedContainerColor = Color(0xFF282F3B),
                unfocusedContainerColor = Color(0xFF1D222B),
                focusedPlaceholderColor = Color.White.copy(alpha = 0.45f),
                unfocusedPlaceholderColor = Color.White.copy(alpha = 0.40f),
            ),
        )
        if (!errorText.isNullOrBlank()) {
            Text(
                text = errorText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(start = 8.dp, top = 4.dp),
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun StatusMessageRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    message: String,
) {
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(24.dp),
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
