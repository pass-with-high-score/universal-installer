package app.pwhs.tv.presentation.receive.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import app.pwhs.core.R as CoreR
import app.pwhs.tv.R
import app.pwhs.tv.TvButtonNoScale
import app.pwhs.tv.TvNoScale
import app.pwhs.tv.presentation.receive.TvCloudPairState

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TvCloudSyncPairDialog(
    state: TvCloudPairState,
    onRequestEmailOtp: (String) -> Unit,
    onVerifyEmailOtp: (String, String) -> Unit,
    onClaimCode: (String) -> Unit,
    onUnlink: () -> Unit,
    onDismiss: () -> Unit,
) {
    val keyboardController = LocalSoftwareKeyboardController.current
    var useEmailMode by remember { mutableStateOf(true) }
    var email by remember { mutableStateOf("") }
    var otp by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    val actionBtnFocus = remember { FocusRequester() }

    Dialog(
        onDismissRequest = { if (!state.isClaiming) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .width(580.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.surface)
                .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f), RoundedCornerShape(24.dp))
                .padding(28.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(
                        painter = painterResource(CoreR.drawable.ic_feature_cloud_sync),
                        contentDescription = null,
                        modifier = Modifier.size(34.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = stringResource(R.string.tv_cloud_pair_dialog_title),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }

                if (state.isLinked) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF1B5E20).copy(alpha = 0.2f))
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = Color(0xFF4CAF50),
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = if (state.boundEmail.isNotBlank()) {
                                "${stringResource(R.string.tv_cloud_pair_linked_badge)} • ${state.boundEmail}"
                            } else {
                                stringResource(R.string.tv_cloud_pair_linked_badge)
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFF4CAF50),
                        )
                    }
                }

                // Mode selector: Email + OTP vs 8-Char Pairing Code
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = { useEmailMode = true },
                        scale = TvButtonNoScale,
                        modifier = Modifier.weight(1f),
                        shape = ButtonDefaults.shape(RoundedCornerShape(10.dp)),
                        colors = ButtonDefaults.colors(
                            containerColor = if (useEmailMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = if (useEmailMode) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                        ),
                    ) {
                        Text(stringResource(R.string.tv_cloud_mode_email), modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                    }
                    Button(
                        onClick = { useEmailMode = false },
                        scale = TvButtonNoScale,
                        modifier = Modifier.weight(1f),
                        shape = ButtonDefaults.shape(RoundedCornerShape(10.dp)),
                        colors = ButtonDefaults.colors(
                            containerColor = if (!useEmailMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = if (!useEmailMode) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                        ),
                    ) {
                        Text(stringResource(R.string.tv_cloud_mode_code), modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                    }
                }

                if (useEmailMode) {
                    TvDialogTextField(
                        value = email,
                        placeholder = stringResource(R.string.tv_cloud_email_placeholder),
                        onValueChange = { email = it },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Done),
                        onDone = {
                            keyboardController?.hide()
                            runCatching { actionBtnFocus.requestFocus() }
                        },
                        onClickSurface = { keyboardController?.show() },
                    )
                    if (state.challengeId != null) {
                        TvDialogTextField(
                            value = otp,
                            placeholder = stringResource(R.string.tv_cloud_otp_placeholder),
                            onValueChange = { raw -> otp = raw.filter { it.isDigit() }.take(6) },
                            isMonospace = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                            onDone = {
                                keyboardController?.hide()
                                runCatching { actionBtnFocus.requestFocus() }
                            },
                            onClickSurface = { keyboardController?.show() },
                        )
                    }
                } else {
                    Text(
                        text = stringResource(R.string.tv_cloud_pair_dialog_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TvDialogTextField(
                        value = code,
                        placeholder = stringResource(R.string.tv_cloud_pair_placeholder),
                        onValueChange = { raw -> code = raw.filter { it.isLetterOrDigit() }.uppercase().take(8) },
                        isMonospace = true,
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Characters,
                            imeAction = ImeAction.Done,
                        ),
                        onDone = {
                            keyboardController?.hide()
                            runCatching { actionBtnFocus.requestFocus() }
                        },
                        onClickSurface = { keyboardController?.show() },
                    )
                }

                if (state.statusMessage != null) {
                    Text(state.statusMessage, style = MaterialTheme.typography.bodySmall, color = Color(0xFF4CAF50))
                }
                if (state.error != null) {
                    Text(state.error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Button(
                        onClick = onDismiss,
                        enabled = !state.isClaiming,
                        scale = TvButtonNoScale,
                        modifier = Modifier.weight(1f),
                        shape = ButtonDefaults.shape(RoundedCornerShape(12.dp)),
                        colors = ButtonDefaults.colors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                        ),
                    ) {
                        Text(
                            text = stringResource(R.string.tv_dialog_btn_cancel),
                            modifier = Modifier.fillMaxWidth(),
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (state.isLinked) {
                        Button(
                            onClick = onUnlink,
                            enabled = !state.isClaiming,
                            scale = TvButtonNoScale,
                            modifier = Modifier.weight(1.2f),
                            shape = ButtonDefaults.shape(RoundedCornerShape(12.dp)),
                            colors = ButtonDefaults.colors(
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                            ),
                        ) {
                            Icon(Icons.Rounded.LinkOff, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.tv_cloud_pair_unlink_btn),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    val primaryEnabled = if (useEmailMode) {
                        if (state.challengeId == null) email.contains("@") && !state.isClaiming
                        else otp.length == 6 && !state.isClaiming
                    } else {
                        code.length >= 6 && !state.isClaiming
                    }
                    val primaryLabel = when {
                        state.isClaiming -> stringResource(R.string.tv_cloud_pair_claiming)
                        useEmailMode && state.challengeId == null -> stringResource(R.string.tv_cloud_send_otp_btn)
                        useEmailMode -> stringResource(R.string.tv_cloud_verify_otp_btn)
                        else -> stringResource(R.string.tv_cloud_pair_claim_btn)
                    }
                    Button(
                        onClick = {
                            if (useEmailMode) {
                                if (state.challengeId == null) onRequestEmailOtp(email)
                                else onVerifyEmailOtp(email, otp)
                            } else {
                                onClaimCode(code)
                            }
                        },
                        enabled = primaryEnabled,
                        scale = TvButtonNoScale,
                        modifier = Modifier
                            .weight(1.3f)
                            .focusRequester(actionBtnFocus),
                        shape = ButtonDefaults.shape(RoundedCornerShape(12.dp)),
                    ) {
                        Icon(Icons.Rounded.Link, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = primaryLabel,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvDialogTextField(
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit,
    keyboardOptions: KeyboardOptions,
    onDone: () -> Unit,
    onClickSurface: () -> Unit,
    isMonospace: Boolean = false,
) {
    val keyboardController = LocalSoftwareKeyboardController.current
    val textFieldFocus = remember { FocusRequester() }
    var isFocused by remember { mutableStateOf(false) }
    Surface(
        onClick = {
            runCatching { textFieldFocus.requestFocus() }
            keyboardController?.show()
            onClickSurface()
        },
        scale = TvNoScale,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(14.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
            focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
        ),
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { isFocused = it.hasFocus }
            .border(
                width = if (isFocused) 2.dp else 1.dp,
                color = if (isFocused) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f),
                shape = RoundedCornerShape(14.dp),
            ),
    ) {
        Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp)) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    style = MaterialTheme.typography.titleMedium,
                    fontFamily = if (isMonospace) FontFamily.Monospace else FontFamily.Default,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.titleMedium.copy(
                    color = MaterialTheme.colorScheme.onSurface,
                    fontFamily = if (isMonospace) FontFamily.Monospace else FontFamily.Default,
                    fontWeight = if (isMonospace) FontWeight.Bold else FontWeight.Medium,
                    letterSpacing = if (isMonospace) 3.sp else 0.sp,
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = keyboardOptions,
                keyboardActions = KeyboardActions(onDone = { onDone() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(textFieldFocus)
                    .onFocusChanged {
                        if (it.isFocused) {
                            keyboardController?.show()
                        }
                    },
            )
        }
    }
}
