// SPDX-FileCopyrightText: 2017-2026 Alexey Rochev <equeim@gmail.com>
//
// SPDX-License-Identifier: GPL-3.0-or-later

package org.equeim.tremotesf.ui.serversettings

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.parcelize.Parcelize
import org.equeim.tremotesf.R
import org.equeim.tremotesf.rpc.GlobalRpcClient
import org.equeim.tremotesf.rpc.RpcClient
import org.equeim.tremotesf.rpc.RpcRequestState
import org.equeim.tremotesf.rpc.performRecoveringRequestIntoStateFlow
import org.equeim.tremotesf.rpc.requests.SpeedLimits
import org.equeim.tremotesf.rpc.requests.TransferRate
import org.equeim.tremotesf.rpc.requests.getSpeedLimits
import org.equeim.tremotesf.rpc.requests.setSpeedLimits
import org.equeim.tremotesf.ui.Destination
import org.equeim.tremotesf.ui.NavController
import org.equeim.tremotesf.ui.ScreenPreview
import org.equeim.tremotesf.ui.components.TremotesfIntegerNumberInputFieldState
import org.equeim.tremotesf.ui.components.TremotesfNumberInputField
import org.equeim.tremotesf.ui.components.TremotesfSectionHeader
import org.equeim.tremotesf.ui.components.TremotesfSwitchWithText
import org.equeim.tremotesf.ui.components.rememberTremotesfIntegerNumberInputFieldState

@Parcelize
data object ServerSettingsSpeedDestination : Destination {
    @Composable
    override fun Content(navController: NavController) {
        val model = viewModel<SpeedScreenViewModel>()
        ServerSettingsSpeedScreen(
            settingsRequestState = model.settings.collectAsStateWithLifecycle(),
            navigateUp = navController::popBackStack,
            downloadSpeedLimited = model.downloadSpeedLimited,
            downloadSpeedLimit = model.downloadSpeedLimit,
            uploadSpeedLimited = model.uploadSpeedLimited,
            uploadSpeedLimit = model.uploadSpeedLimit,
            backgroundRpcRequestsErrors = GlobalRpcClient.backgroundRpcRequestsErrors
        )
    }
}

@Composable
private fun ServerSettingsSpeedScreen(
    settingsRequestState: State<RpcRequestState<Any>>,
    navigateUp: () -> Unit,
    downloadSpeedLimited: ServerSettingsProperty<Boolean>,
    downloadSpeedLimit: TremotesfIntegerNumberInputFieldState,
    uploadSpeedLimited: ServerSettingsProperty<Boolean>,
    uploadSpeedLimit: TremotesfIntegerNumberInputFieldState,
    backgroundRpcRequestsErrors: ReceiveChannel<GlobalRpcClient.BackgroundRpcRequestError>
) {
    ServerSettingsCategory(
        title = R.string.server_settings_speed,
        settingsRequestState = settingsRequestState,
        navigateUp = navigateUp,
        backgroundRpcRequestsErrors = backgroundRpcRequestsErrors
    ) { horizontalPadding ->
        TremotesfSectionHeader(R.string.limits, modifier = Modifier.padding(horizontal = horizontalPadding))
        TremotesfSwitchWithText(
            checked = downloadSpeedLimited.value,
            text = R.string.download_noun,
            onCheckedChange = downloadSpeedLimited::update,
            modifier = Modifier.fillMaxWidth(),
            horizontalContentPadding = horizontalPadding
        )
        TremotesfNumberInputField(
            state = downloadSpeedLimit,
            range = SPEED_LIMIT_RANGE,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = horizontalPadding),
            enabled = downloadSpeedLimited.value,
            suffix = R.string.text_field_suffix_kbps
        )
        TremotesfSwitchWithText(
            checked = uploadSpeedLimited.value,
            text = R.string.upload_noun,
            onCheckedChange = uploadSpeedLimited::update,
            modifier = Modifier.fillMaxWidth(),
            horizontalContentPadding = horizontalPadding
        )
        TremotesfNumberInputField(
            state = uploadSpeedLimit,
            range = SPEED_LIMIT_RANGE,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = horizontalPadding),
            enabled = uploadSpeedLimited.value,
            suffix = R.string.text_field_suffix_kbps
        )
    }
}

private val SPEED_LIMIT_RANGE: LongRange = 1..SpeedLimits.MAX_LIMIT.kiloBytesPerSecond
private const val DEFAULT_SPEED_LIMIT = 1000L

@Preview
@Composable
private fun ServerSettingsSpeedScreenPreview() = ScreenPreview {
    ServerSettingsSpeedScreen(
        settingsRequestState = remember { mutableStateOf(RpcRequestState.Loaded(Unit)) },
        navigateUp = {},
        downloadSpeedLimited = remember { ServerSettingsBooleanProperty {} },
        downloadSpeedLimit = rememberTremotesfIntegerNumberInputFieldState(),
        uploadSpeedLimited = remember { ServerSettingsBooleanProperty {} },
        uploadSpeedLimit = rememberTremotesfIntegerNumberInputFieldState(),
        backgroundRpcRequestsErrors = remember { Channel() }
    )
}

class SpeedScreenViewModel : ViewModel() {
    val settings: StateFlow<RpcRequestState<Any>> =
        GlobalRpcClient.performRecoveringRequestIntoStateFlow(viewModelScope) { setInitialState(getSpeedLimits()) }

    val downloadSpeedLimited: ServerSettingsProperty<Boolean> = ServerSettingsBooleanProperty { updateLimits() }

    val downloadSpeedLimit: TremotesfIntegerNumberInputFieldState =
        ServerSettingsIntegerNumberInputFieldState { updateLimits() }

    val uploadSpeedLimited: ServerSettingsProperty<Boolean> = ServerSettingsBooleanProperty { updateLimits() }

    val uploadSpeedLimit: TremotesfIntegerNumberInputFieldState =
        ServerSettingsIntegerNumberInputFieldState { updateLimits() }

    // rqbit can only set all limits at once
    private val updateMutex = Mutex()

    private suspend fun RpcClient.updateLimits() = updateMutex.withLock {
        setSpeedLimits(
            SpeedLimits(
                download = getLimit(downloadSpeedLimited, downloadSpeedLimit),
                upload = getLimit(uploadSpeedLimited, uploadSpeedLimit)
            )
        )
    }

    private fun getLimit(
        limited: ServerSettingsProperty<Boolean>,
        limit: TremotesfIntegerNumberInputFieldState
    ): TransferRate? = if (limited.value) TransferRate.fromKiloBytesPerSecond(limit.numberValue) else null

    private fun setInitialState(limits: SpeedLimits) {
        downloadSpeedLimited.reset(limits.download != null)
        downloadSpeedLimit.reset(limits.download.toInitialValue())
        uploadSpeedLimited.reset(limits.upload != null)
        uploadSpeedLimit.reset(limits.upload.toInitialValue())
    }

    private fun TransferRate?.toInitialValue(): Long = this?.kiloBytesPerSecond?.coerceAtLeast(1) ?: DEFAULT_SPEED_LIMIT
}
