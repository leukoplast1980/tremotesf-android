// SPDX-FileCopyrightText: 2017-2026 Alexey Rochev <equeim@gmail.com>
//
// SPDX-License-Identifier: GPL-3.0-or-later

package org.equeim.tremotesf.ui.torrentslist

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.metadata
import androidx.navigation3.scene.DialogSceneStrategy.Companion.DialogKey
import kotlinx.coroutines.flow.StateFlow
import kotlinx.parcelize.Parcelize
import org.equeim.tremotesf.R
import org.equeim.tremotesf.rpc.GlobalRpcClient
import org.equeim.tremotesf.rpc.RpcRequestState
import org.equeim.tremotesf.rpc.performPeriodicRequestIntoStateFlow
import org.equeim.tremotesf.rpc.requests.FileSize
import org.equeim.tremotesf.rpc.requests.SessionStats
import org.equeim.tremotesf.rpc.requests.TransferRate
import org.equeim.tremotesf.rpc.requests.getSessionStats
import org.equeim.tremotesf.ui.Destination
import org.equeim.tremotesf.ui.NavController
import org.equeim.tremotesf.ui.ScreenPreview
import org.equeim.tremotesf.ui.components.TremotesfAlertDialogContent
import org.equeim.tremotesf.ui.components.TremotesfDetailsGrid
import org.equeim.tremotesf.ui.components.TremotesfScreenContentWithPlaceholder
import org.equeim.tremotesf.ui.components.TremotesfSectionHeader
import org.equeim.tremotesf.ui.utils.formatDuration
import org.equeim.tremotesf.ui.utils.rememberFileSizeFormatter
import kotlin.time.Duration.Companion.days

@Parcelize
data object ServerStatsDialogDestination : Destination {
    @Composable
    override fun Content(navController: NavController) {
        val model = viewModel<ServerStatsDialogScreenViewModel>()
        ServerStatsDialogContent(
            stats = model.stats.collectAsStateWithLifecycle().value,
            onDismissRequest = navController::popBackStack
        )
    }

    override val metadata: Map<String, Any>
        get() = metadata { put(DialogKey, DialogProperties()) }
}

@Composable
private fun ServerStatsDialogContent(
    stats: RpcRequestState<SessionStats>,
    onDismissRequest: () -> Unit
) {
    TremotesfAlertDialogContent(
        title = { Text(stringResource(R.string.server_stats)) },
        text = {
            TremotesfScreenContentWithPlaceholder(
                requestState = stats,
                placeholdersModifier = Modifier.fillMaxWidth(),
                content = { stats ->
                    TremotesfDetailsGrid(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                    ) {
                        val fileSizeFormatter = rememberFileSizeFormatter()

                        TremotesfSectionHeader(R.string.current_session, Modifier.span { maxLineSpan })

                        CompositionLocalProvider(LocalTextStyle provides MaterialTheme.typography.bodyMedium) {
                            Text(stringResource(R.string.downloaded))
                            Text(fileSizeFormatter.formatFileSize(stats.downloaded))

                            Text(stringResource(R.string.uploaded))
                            Text(fileSizeFormatter.formatFileSize(stats.uploaded))

                            Text(stringResource(R.string.duration))
                            Text(formatDuration(stats.active))
                        }
                    }
                }
            )
        },
        buttons = { TextButton(onClick = onDismissRequest) { Text(stringResource(R.string.close)) } }
    )
}

@Preview
@Composable
private fun ServerStatsDialogPreview() = ScreenPreview {
    ServerStatsDialogContent(
        stats = remember {
            RpcRequestState.Loaded(
                SessionStats(
                    downloadSpeed = TransferRate.fromKiloBytesPerSecond(666),
                    uploadSpeed = TransferRate.fromKiloBytesPerSecond(7777777),
                    downloaded = FileSize.fromBytes(4535445),
                    uploaded = FileSize.fromBytes(454533),
                    active = 69.days
                )
            )
        },
        onDismissRequest = {}
    )
}

class ServerStatsDialogScreenViewModel : ViewModel() {
    val stats: StateFlow<RpcRequestState<SessionStats>> =
        GlobalRpcClient.performPeriodicRequestIntoStateFlow(viewModelScope) { getSessionStats() }
}
