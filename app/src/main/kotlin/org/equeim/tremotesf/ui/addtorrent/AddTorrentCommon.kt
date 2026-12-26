// SPDX-FileCopyrightText: 2017-2026 Alexey Rochev <equeim@gmail.com>
//
// SPDX-License-Identifier: GPL-3.0-or-later

package org.equeim.tremotesf.ui.addtorrent

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.Resources
import android.os.Parcelable
import android.view.View
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.text.input.ImeAction
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.get
import kotlinx.parcelize.Parcelize
import org.equeim.tremotesf.R
import org.equeim.tremotesf.ui.Dimens
import org.equeim.tremotesf.ui.NavController
import org.equeim.tremotesf.ui.NavigationActivity
import org.equeim.tremotesf.ui.components.DownloadDirectoryItem
import org.equeim.tremotesf.ui.components.TremotesfDownloadDirectoryField
import org.equeim.tremotesf.ui.components.TremotesfSwitchWithText
import org.equeim.tremotesf.ui.torrentslist.TorrentsListDestination
import org.equeim.tremotesf.ui.torrentslist.TorrentsListScreenViewModel

@Suppress("UnusedReceiverParameter")
@Composable
fun ColumnScope.CommonAddTorrentParameters(
    downloadDirectory: MutableState<String>,
    allDownloadDirectories: SnapshotStateList<DownloadDirectoryItem>,
    startAddedTorrents: MutableState<Boolean>
) {
    val horizontalPadding = Dimens.screenContentPaddingHorizontal()

    TremotesfDownloadDirectoryField(
        downloadDirectory = downloadDirectory.value,
        onDownloadDirectoryChanged = downloadDirectory::value::set,
        allDownloadDirectories = allDownloadDirectories,
        removeDownloadDirectory = allDownloadDirectories::remove,
        label = R.string.download_directory,
        imeAction = ImeAction.Next,
        supportingText = R.string.download_directory_hint,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding)
    )

    TremotesfSwitchWithText(
        checked = startAddedTorrents.value,
        onCheckedChange = startAddedTorrents::value::set,
        text = R.string.start_downloading_after_adding,
        horizontalContentPadding = horizontalPadding,
        modifier = Modifier.fillMaxWidth()
    )

}

@Parcelize
sealed interface AddTorrentState : Parcelable {
    // Intermediary state
    data object CheckingIfTorrentExists : AddTorrentState

    // Terminal state
    data class Finished(val existingTorrentsMessage: ExistingTorrentsMessage? = null) : AddTorrentState
}

@Composable
fun HandleFinishedAddTorrentState(
    state: State<AddTorrentState?>,
    navController: NavController,
) {
    val state = state.value
    if (state is AddTorrentState.Finished) {
        val owner = navController.viewModelStoreOwnerForDestinationOrNull<TorrentsListDestination>()
        val activity = checkNotNull(LocalActivity.current) as ComponentActivity
        SideEffect(Unit) {
            if (state.existingTorrentsMessage != null) {
                showExistingTorrentsMessageAfterAddingTorrent(
                    message = state.existingTorrentsMessage,
                    context = activity,
                    torrentsListScreenViewModelStoreOwner = owner
                )
            }
            activity.onBackPressedDispatcher.onBackPressed()
        }
    }
}

private fun showExistingTorrentsMessageAfterAddingTorrent(
    message: ExistingTorrentsMessage,
    context: Context,
    torrentsListScreenViewModelStoreOwner: ViewModelStoreOwner?
) {
    if (torrentsListScreenViewModelStoreOwner != null) {
        val viewModel =
            ViewModelProvider.create(torrentsListScreenViewModelStoreOwner).get<TorrentsListScreenViewModel>()
        viewModel.showExistingTorrentsMessage.value = message
    } else {
        Toast.makeText(
            context,
            message.getDisplayText(context.resources),
            Toast.LENGTH_SHORT
        ).show()
    }
}

@Parcelize
data class ExistingTorrentsMessage(val torrentNames: List<String>) : Parcelable {
    fun getDisplayText(resources: Resources): String {
        return if (torrentNames.size == 1) {
            resources.getString(
                R.string.torrent_duplicate_not_merging_trackers,
                torrentNames.first()
            )
        } else {
            resources.getString(
                R.string.torrents_duplicates_not_merging_trackers,
                buildMultipleTorrentsListString(
                    torrentNames = torrentNames,
                    isRtl = resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL
                )
            )
        }
    }
}

@Composable
fun ShowExistingTorrentsMessage(
    existingTorrentsMessage: MutableState<ExistingTorrentsMessage?>,
    snackbarHostState: SnackbarHostState
) {
    val messageString = existingTorrentsMessage.value?.let {
        val resources = LocalResources.current
        remember(it, resources) { it.getDisplayText(resources) }
    }
    if (messageString != null) {
        LaunchedEffect(messageString) {
            try {
                snackbarHostState.showSnackbar(
                    message = messageString,
                    withDismissAction = true,
                    duration = SnackbarDuration.Short
                )
            } finally {
                existingTorrentsMessage.value = null
            }
        }
    }
}

private fun buildMultipleTorrentsListString(torrentNames: List<String>, isRtl: Boolean): String = buildString {
    for ((index, torrentName) in torrentNames.withIndex()) {
        if (isRtl) {
            append(torrentName)
            append('\u00a0') // NBSP
            append('\u2022') // Dot
        } else {
            append('\u2022') // Dot
            append('\u00a0') // NBSP
            append(torrentName)
        }
        if (index != torrentNames.lastIndex) {
            append('\n')
        }
    }
}

fun NavController.popBackStackOrStartNewTask(activity: Activity) {
    if (activity.isTaskRoot) {
        popBackStack()
    } else {
        activity.startActivity(
            Intent(
                activity,
                NavigationActivity::class.java
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        )
        activity.finish()
    }
}
