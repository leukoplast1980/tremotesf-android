// SPDX-FileCopyrightText: 2017-2026 Alexey Rochev <equeim@gmail.com>
//
// SPDX-License-Identifier: GPL-3.0-or-later

package org.equeim.tremotesf.ui.torrentproperties

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import org.equeim.tremotesf.R
import org.equeim.tremotesf.rpc.requests.FileSize
import org.equeim.tremotesf.rpc.requests.TorrentStatus
import org.equeim.tremotesf.rpc.requests.TransferRate
import org.equeim.tremotesf.rpc.requests.torrentproperties.TorrentDetails
import org.equeim.tremotesf.ui.ComponentPreview
import org.equeim.tremotesf.ui.Dimens
import org.equeim.tremotesf.ui.components.TremotesfDetailsGrid
import org.equeim.tremotesf.ui.components.TremotesfSectionHeader
import org.equeim.tremotesf.ui.utils.formatTorrentEta
import org.equeim.tremotesf.ui.utils.rememberFileSizeFormatter
import kotlin.time.Duration.Companion.seconds

@Composable
fun DetailsTab(
    innerPadding: PaddingValues,
    torrentDetails: TorrentDetails
) {
    TremotesfDetailsGrid(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(innerPadding)
            .padding(Dimens.screenContentPadding())
    ) {
        val fileSizeFormatter = rememberFileSizeFormatter()
        TremotesfSectionHeader(
            R.string.activity,
            modifier = Modifier.span { maxLineSpan }
        )

        CompositionLocalProvider(LocalTextStyle provides MaterialTheme.typography.bodyMedium) {
            Text(stringResource(R.string.completed))
            Text(fileSizeFormatter.formatFileSize(torrentDetails.completedSize))

            Text(stringResource(R.string.download_speed))
            Text(fileSizeFormatter.formatTransferRate(torrentDetails.downloadSpeed))

            Text(stringResource(R.string.upload_speed))
            Text(fileSizeFormatter.formatTransferRate(torrentDetails.uploadSpeed))

            Text(stringResource(R.string.eta))
            Text(formatTorrentEta(torrentDetails.eta))

            Text(stringResource(R.string.peers))
            Text(torrentDetails.peersCount.toString())
        }

        // rqbit resets these when torrent is paused or restarted
        TremotesfSectionHeader(
            R.string.current_session,
            modifier = Modifier
                .span { maxLineSpan }
                .padding(top = Dimens.SpacingSmall)
        )

        CompositionLocalProvider(LocalTextStyle provides MaterialTheme.typography.bodyMedium) {
            Text(stringResource(R.string.downloaded))
            Text(fileSizeFormatter.formatFileSize(torrentDetails.totalDownloaded))

            Text(stringResource(R.string.uploaded))
            Text(fileSizeFormatter.formatFileSize(torrentDetails.totalUploaded))
        }

        TremotesfSectionHeader(
            R.string.information,
            modifier = Modifier
                .span { maxLineSpan }
                .padding(top = Dimens.SpacingSmall)
        )

        CompositionLocalProvider(LocalTextStyle provides MaterialTheme.typography.bodyMedium) {
            Text(stringResource(R.string.total_size))
            Text(fileSizeFormatter.formatFileSize(torrentDetails.totalSize))

            Text(stringResource(R.string.location))
            SelectionContainer {
                Text(torrentDetails.location)
            }

            Text(stringResource(R.string.hash))
            SelectionContainer {
                Text(torrentDetails.hashString)
            }
        }
    }
}

@Preview
@Composable
private fun DetailsTabPreview() = ComponentPreview {
    DetailsTab(
        innerPadding = PaddingValues(),
        torrentDetails = TORRENT_DETAILS_FOR_PREVIEW
    )
}

private val TORRENT_DETAILS_FOR_PREVIEW: TorrentDetails by lazy {
    TorrentDetails(
        id = 42,
        hashString = "",
        name = "Cat.",
        status = TorrentStatus.Downloading,
        location = "/tmp",
        eta = 666.seconds,
        totalSize = FileSize.fromBytes(11111111),
        completedSize = FileSize.fromBytes(1),
        totalDownloaded = FileSize.fromBytes(111),
        totalUploaded = FileSize.fromBytes(777),
        downloadSpeed = TransferRate.fromKiloBytesPerSecond(100000),
        uploadSpeed = TransferRate.fromKiloBytesPerSecond(10000),
        peersCount = 33
    )
}
