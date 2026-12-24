package app.pistelab.android.ui.settings

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import app.pistelab.android.R
import app.pistelab.android.domain.billing.TipJarProductId
import app.pistelab.android.domain.billing.TipJarState
import app.pistelab.android.ui.theme.AlpineGreen
import app.pistelab.android.ui.theme.BorderSubtle
import app.pistelab.android.ui.theme.GlacierCyan
import app.pistelab.android.ui.theme.SignalAmber
import app.pistelab.android.ui.theme.TextPrimary
import app.pistelab.android.ui.theme.TextSecondary

internal fun launchStravaCustomTab(context: Context, url: String) {
    val uri = url.toUri()
    val browserPackage = resolveDefaultBrowserPackage(context)
    val customTabsIntent = CustomTabsIntent.Builder()
        .setShowTitle(true)
        .build()
    if (context !is Activity) {
        customTabsIntent.intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    if (browserPackage != null) {
        customTabsIntent.intent.setPackage(browserPackage)
    }
    runCatching {
        customTabsIntent.launchUrl(context, uri)
    }.onFailure {
        val unscopedCustomTab = CustomTabsIntent.Builder()
            .setShowTitle(true)
            .build()
        if (context !is Activity) {
            unscopedCustomTab.intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching {
            unscopedCustomTab.launchUrl(context, uri)
        }.onFailure {
            val fallback = Intent(Intent.ACTION_VIEW, uri).apply {
                addCategory(Intent.CATEGORY_BROWSABLE)
                if (browserPackage != null) {
                    setPackage(browserPackage)
                }
                if (context !is Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            runCatching { context.startActivity(fallback) }
        }
    }
}

private fun resolveDefaultBrowserPackage(context: Context): String? {
    return runCatching {
        val probe = Intent(Intent.ACTION_VIEW, "https://example.com".toUri()).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
        }
        val pm = context.packageManager
        val defaultPkg = pm.resolveActivity(probe, PackageManager.MATCH_DEFAULT_ONLY)
            ?.activityInfo
            ?.packageName
            ?.trim()
        if (!defaultPkg.isNullOrEmpty() && defaultPkg != "android") {
            return@runCatching defaultPkg
        }
        pm.queryIntentActivities(probe, 0)
            .mapNotNull { it.activityInfo?.packageName?.trim() }
            .firstOrNull { it.isNotEmpty() && it != "android" }
    }.getOrNull()
}

@Composable
internal fun SettingsPlayTipJarSection(
    tipJarState: TipJarState,
    isSupporter: Boolean,
    feedbackMessageRes: Int?,
    onSelectTip: (TipJarProductId) -> Unit,
    onRetryLoad: () -> Unit
) {
    SettingsSectionCard {
        if (isSupporter) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = SignalAmber.copy(alpha = 0.16f),
                border = BorderStroke(1.dp, SignalAmber.copy(alpha = 0.6f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.FavoriteBorder,
                        contentDescription = null,
                        tint = SignalAmber,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = stringResource(R.string.play_tip_supporter_badge),
                        style = MaterialTheme.typography.labelMedium,
                        color = SignalAmber,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Text(
            text = stringResource(R.string.settings_support_card_desc),
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary
        )

        if (feedbackMessageRes != null) {
            Text(
                text = stringResource(feedbackMessageRes),
                style = MaterialTheme.typography.labelMedium,
                color = AlpineGreen
            )
        }

        val anyAvailable = tipJarState.products.any { it.isAvailable }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            tipJarState.products.forEach { product ->
                val labelRes = when (product.id) {
                    TipJarProductId.COFFEE -> R.string.play_tip_coffee_label
                    TipJarProductId.BEER -> R.string.play_tip_beer_label
                    TipJarProductId.SKIPASS -> R.string.play_tip_skipass_label
                }
                val isBusy = tipJarState.activePurchaseProductId == product.id
                Surface(
                    onClick = { onSelectTip(product.id) },
                    enabled = product.isAvailable && tipJarState.activePurchaseProductId == null,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(
                        1.dp,
                        if (product.isAvailable) GlacierCyan.copy(alpha = 0.45f) else BorderSubtle
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(labelRes),
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (product.isAvailable) TextPrimary else TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 10.dp)
                        )
                        if (isBusy || tipJarState.isLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = GlacierCyan
                            )
                        } else {
                            Text(
                                text = product.formattedPrice ?: "—",
                                style = MaterialTheme.typography.labelLarge,
                                color = if (product.isAvailable) GlacierCyan else TextSecondary,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        if (!tipJarState.isLoading && !anyAvailable) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onRetryLoad) {
                    Text(
                        text = stringResource(R.string.play_tip_retry_load),
                        style = MaterialTheme.typography.labelMedium,
                        color = GlacierCyan
                    )
                }
            }
        }
    }
}
