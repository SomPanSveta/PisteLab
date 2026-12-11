package app.pistelab.android.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import app.pistelab.android.R
import app.pistelab.android.data.remote.strava.StravaAuthManager
import app.pistelab.android.ui.theme.AlpineGreen
import app.pistelab.android.ui.theme.BorderSubtle
import app.pistelab.android.ui.theme.GlacierCyan
import app.pistelab.android.ui.theme.OledBlack
import app.pistelab.android.ui.theme.OnGlacierCyan
import app.pistelab.android.ui.theme.PisteLabDimens
import app.pistelab.android.ui.theme.RescueRed
import app.pistelab.android.ui.theme.SurfaceElevated
import app.pistelab.android.ui.theme.TextPrimary
import app.pistelab.android.ui.theme.TextSecondary

@Composable
fun StravaCredentialsSetupDialog(
    initialClientId: String,
    hasCustomOverride: Boolean,
    onSaveAndConnect: (clientId: String, clientSecret: String) -> Unit,
    onClearCustomCredentials: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var clientIdInput by rememberSaveable(initialClientId) { mutableStateOf(initialClientId) }
    var clientSecretInput by rememberSaveable { mutableStateOf("") }
    var revealSecret by rememberSaveable { mutableStateOf(false) }
    var domainCopied by rememberSaveable { mutableStateOf(false) }

    val sanitizedId = clientIdInput.trim()
    val sanitizedSecret = clientSecretInput.trim()
    val isValid = sanitizedId.isNotEmpty() &&
        sanitizedId.all { it.isDigit() } &&
        sanitizedSecret.length >= 6

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceElevated,
        title = {
            Text(
                text = stringResource(R.string.strava_setup_dialog_title),
                color = TextPrimary
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = stringResource(R.string.strava_setup_dialog_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )

                OutlinedButton(
                    onClick = {
                        val intent = Intent(
                            Intent.ACTION_VIEW,
                            StravaAuthManager.STRAVA_API_PORTAL_URL.toUri()
                        )
                        runCatching { context.startActivity(intent) }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 44.dp),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, GlacierCyan)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                        contentDescription = null,
                        tint = GlacierCyan,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = stringResource(R.string.strava_setup_open_portal),
                        color = GlacierCyan,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }

                // 1-tap copyable Authorization Callback Domain pill ("pistelab.app")
                Surface(
                    onClick = {
                        copyTextToClipboard(
                            context = context,
                            text = StravaAuthManager.CALLBACK_HOST
                        )
                        domainCopied = true
                    },
                    shape = RoundedCornerShape(12.dp),
                    color = OledBlack,
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (domainCopied) AlpineGreen else BorderSubtle
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.strava_setup_callback_domain_label),
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = stringResource(R.string.strava_callback_domain_literal),
                                style = MaterialTheme.typography.bodyMedium,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = if (domainCopied) AlpineGreen else GlacierCyan,
                                maxLines = 1
                            )
                        }
                        Icon(
                            imageVector = if (domainCopied) {
                                Icons.Outlined.Check
                            } else {
                                Icons.Outlined.ContentCopy
                            },
                            contentDescription = stringResource(R.string.strava_setup_copy_domain_desc),
                            tint = if (domainCopied) AlpineGreen else GlacierCyan,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                OutlinedTextField(
                    value = clientIdInput,
                    onValueChange = { raw ->
                        clientIdInput = raw.filter { !it.isWhitespace() }
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    label = {
                        Text(text = stringResource(R.string.strava_setup_client_id_label))
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = clientSecretInput,
                    onValueChange = { raw ->
                        clientSecretInput = raw.filter { !it.isWhitespace() }
                    },
                    singleLine = true,
                    visualTransformation = if (revealSecret) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    label = {
                        Text(text = stringResource(R.string.strava_setup_client_secret_label))
                    },
                    trailingIcon = {
                        IconButton(onClick = { revealSecret = !revealSecret }) {
                            Icon(
                                imageVector = if (revealSecret) {
                                    Icons.Outlined.VisibilityOff
                                } else {
                                    Icons.Outlined.Visibility
                                },
                                contentDescription = stringResource(R.string.strava_setup_toggle_secret_desc)
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                if (hasCustomOverride) {
                    TextButton(
                        onClick = onClearCustomCredentials,
                        modifier = Modifier.align(Alignment.Start)
                    ) {
                        Text(
                            text = stringResource(R.string.strava_setup_clear_keys),
                            color = RescueRed
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSaveAndConnect(sanitizedId, sanitizedSecret) },
                enabled = isValid,
                modifier = Modifier.heightIn(min = PisteLabDimens.GloveSecondaryControlMinHeight),
                colors = ButtonDefaults.buttonColors(
                    containerColor = GlacierCyan,
                    contentColor = OnGlacierCyan
                )
            ) {
                Text(
                    text = stringResource(R.string.strava_setup_save_and_connect),
                    maxLines = 1
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = stringResource(R.string.history_delete_cancel),
                    color = TextSecondary
                )
            }
        }
    )
}

private fun copyTextToClipboard(context: Context, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        ?: return
    clipboard.setPrimaryClip(ClipData.newPlainText("Strava Callback Domain", text))
}
