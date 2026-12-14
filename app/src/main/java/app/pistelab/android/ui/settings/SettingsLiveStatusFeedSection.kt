package app.pistelab.android.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Sensors
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.pistelab.android.R
import app.pistelab.android.data.remote.status.LiveStatusPreferencesRepository
import app.pistelab.android.data.remote.status.ResortLiveStatusRepository
import app.pistelab.android.ui.components.BentoCard
import app.pistelab.android.ui.components.BentoHairlineDivider
import app.pistelab.android.ui.components.PisteLabSwitch
import app.pistelab.android.ui.i18n.UiText
import app.pistelab.android.ui.i18n.asString
import app.pistelab.android.ui.theme.AlpineGreen
import app.pistelab.android.ui.theme.BorderSubtle
import app.pistelab.android.ui.theme.GlacierCyan
import app.pistelab.android.ui.theme.OnGlacierCyan
import app.pistelab.android.ui.theme.RescueRed
import app.pistelab.android.ui.theme.TextSecondary
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@Immutable
data class LiveStatusSettingsUiState(
    val savedFeedUrl: String = "",
    val draftFeedUrl: String = "",
    val showStatusOverlayOnMap: Boolean = true,
    val isTesting: Boolean = false,
    val feedbackMessage: UiText? = null,
    val feedbackIsError: Boolean = false
) {
    val hasSavedUrl: Boolean
        get() = savedFeedUrl.isNotBlank()

    val isDirty: Boolean
        get() = draftFeedUrl.trim() != savedFeedUrl.trim()
}

@HiltViewModel
class LiveStatusSettingsViewModel @Inject constructor(
    private val liveStatusPreferencesRepository: LiveStatusPreferencesRepository,
    private val resortLiveStatusRepository: ResortLiveStatusRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(LiveStatusSettingsUiState())
    val uiState: StateFlow<LiveStatusSettingsUiState> = _uiState.asStateFlow()

    private var hasSeededDraft = false

    init {
        viewModelScope.launch {
            liveStatusPreferencesRepository.preferences.collect { prefs ->
                _uiState.update { current ->
                    val nextDraft = if (!hasSeededDraft) {
                        hasSeededDraft = true
                        prefs.customFeedUrl
                    } else {
                        current.draftFeedUrl
                    }
                    current.copy(
                        savedFeedUrl = prefs.customFeedUrl,
                        draftFeedUrl = nextDraft,
                        showStatusOverlayOnMap = prefs.showStatusOverlayOnMap
                    )
                }
            }
        }
    }

    fun onDraftUrlChanged(value: String) {
        _uiState.update {
            it.copy(
                draftFeedUrl = value,
                feedbackMessage = null
            )
        }
    }

    fun onToggleShowOnMap(enabled: Boolean) {
        viewModelScope.launch {
            liveStatusPreferencesRepository.setShowStatusOverlayOnMap(enabled)
        }
    }

    fun onSaveClick() {
        val candidate = _uiState.value.draftFeedUrl.trim()
        if (candidate.isNotEmpty() && !isValidHttpUrlTemplate(candidate)) {
            _uiState.update {
                it.copy(
                    feedbackMessage = UiText.StringResource(R.string.live_status_settings_invalid_url),
                    feedbackIsError = true
                )
            }
            return
        }
        viewModelScope.launch {
            liveStatusPreferencesRepository.setCustomFeedUrl(candidate)
            _uiState.update {
                it.copy(
                    savedFeedUrl = candidate,
                    draftFeedUrl = candidate,
                    feedbackMessage = UiText.StringResource(
                        if (candidate.isEmpty()) {
                            R.string.live_status_settings_cleared_status
                        } else {
                            R.string.live_status_settings_saved_status
                        }
                    ),
                    feedbackIsError = false
                )
            }
        }
    }

    fun onClearClick() {
        viewModelScope.launch {
            liveStatusPreferencesRepository.clearCustomFeedUrl()
            _uiState.update {
                it.copy(
                    savedFeedUrl = "",
                    draftFeedUrl = "",
                    feedbackMessage = UiText.StringResource(R.string.live_status_settings_cleared_status),
                    feedbackIsError = false
                )
            }
        }
    }

    fun onTestClick() {
        val candidate = _uiState.value.draftFeedUrl.trim()
        if (!isValidHttpUrlTemplate(candidate)) {
            _uiState.update {
                it.copy(
                    feedbackMessage = UiText.StringResource(R.string.live_status_settings_invalid_url),
                    feedbackIsError = true
                )
            }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isTesting = true, feedbackMessage = null) }
            val result = resortLiveStatusRepository.testCustomFeedUrl(rawUrlTemplate = candidate)
            result.onSuccess { snapshot ->
                _uiState.update {
                    it.copy(
                        isTesting = false,
                        feedbackMessage = UiText.StringResource(
                            R.string.live_status_settings_test_success,
                            listOf(
                                snapshot.resortName.ifBlank { snapshot.providerName ?: "OK" },
                                snapshot.totalLiftsCount,
                                snapshot.totalPistesCount
                            )
                        ),
                        feedbackIsError = false
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isTesting = false,
                        feedbackMessage = UiText.StringResource(
                            R.string.live_status_settings_test_failed,
                            listOf(err.message?.take(80) ?: err::class.java.simpleName)
                        ),
                        feedbackIsError = true
                    )
                }
            }
        }
    }

    private fun isValidHttpUrlTemplate(url: String): Boolean {
        val lower = url.lowercase()
        return (lower.startsWith("https://") || lower.startsWith("http://")) && url.length >= 10
    }
}

/**
 * Isolated Live Resort Status Feed section designed for 1-line drop-in integration inside
 * `SettingsScreen.kt` (configures, tests, and clears the optional custom Liftie/JSON feed URL
 * plus the map status overlay toggle).
 */
@Composable
fun SettingsLiveStatusFeedSection(
    modifier: Modifier = Modifier,
    viewModel: LiveStatusSettingsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = stringResource(R.string.live_status_settings_section_title),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 4.dp)
        )

        BentoCard {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Sensors,
                            contentDescription = null,
                            tint = if (state.showStatusOverlayOnMap) AlpineGreen else GlacierCyan,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = stringResource(R.string.live_status_map_overlay_toggle),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    PisteLabSwitch(
                        checked = state.showStatusOverlayOnMap,
                        onCheckedChange = viewModel::onToggleShowOnMap
                    )
                }

                BentoHairlineDivider()

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(R.string.live_status_settings_card_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = stringResource(R.string.live_status_settings_card_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    Text(
                        text = stringResource(R.string.live_status_settings_sk_builtin_note),
                        style = MaterialTheme.typography.labelMedium,
                        color = AlpineGreen
                    )
                }

                OutlinedTextField(
                    value = state.draftFeedUrl,
                    onValueChange = viewModel::onDraftUrlChanged,
                    singleLine = true,
                    label = {
                        Text(
                            text = stringResource(R.string.live_status_settings_url_label),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    placeholder = {
                        Text(
                            text = stringResource(R.string.live_status_settings_url_placeholder),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = viewModel::onSaveClick,
                        enabled = state.isDirty && !state.isTesting,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = GlacierCyan,
                            contentColor = OnGlacierCyan
                        ),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = stringResource(R.string.live_status_settings_save),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    OutlinedButton(
                        onClick = viewModel::onTestClick,
                        enabled = state.draftFeedUrl.isNotBlank() && !state.isTesting,
                        border = BorderStroke(1.dp, GlacierCyan.copy(alpha = 0.65f)),
                        modifier = Modifier.weight(1f)
                    ) {
                        if (state.isTesting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = GlacierCyan
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                        Text(
                            text = stringResource(R.string.live_status_settings_test),
                            color = GlacierCyan,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (state.hasSavedUrl || state.draftFeedUrl.isNotBlank()) {
                        TextButton(
                            onClick = viewModel::onClearClick,
                            enabled = !state.isTesting
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = stringResource(R.string.live_status_settings_clear),
                                tint = RescueRed,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                state.feedbackMessage?.let { feedback ->
                    val accent = if (state.feedbackIsError) RescueRed else AlpineGreen
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = accent.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, accent.copy(alpha = 0.55f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (state.feedbackIsError) {
                                    Icons.Outlined.ErrorOutline
                                } else {
                                    Icons.Outlined.CheckCircle
                                },
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = feedback.asString(),
                                style = MaterialTheme.typography.bodySmall,
                                color = accent,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}
