package app.pwhs.universalinstaller.wearos.presentation.manage

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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

/** Wear OS progress & result dialog for one-tap APKMirror submission. */
@Composable
fun WearApkMirrorDialog(
    state: ApkMirrorSubmitState,
    onCancel: () -> Unit,
    onDismiss: () -> Unit,
) {
    val isInProgress = state is ApkMirrorSubmitState.Preparing ||
        state is ApkMirrorSubmitState.Checking ||
        state is ApkMirrorSubmitState.Uploading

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
