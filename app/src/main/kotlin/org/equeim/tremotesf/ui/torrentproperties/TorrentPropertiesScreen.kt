// SPDX-FileCopyrightText: 2017-2026 Alexey Rochev <equeim@gmail.com>
//
// SPDX-License-Identifier: GPL-3.0-or-later

package org.equeim.tremotesf.ui.torrentproperties

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.parcelize.Parcelize
import org.equeim.tremotesf.R
import org.equeim.tremotesf.rpc.GlobalRpcClient
import org.equeim.tremotesf.rpc.RpcRequestState
import org.equeim.tremotesf.rpc.requests.TorrentStatus
import org.equeim.tremotesf.rpc.requests.torrentproperties.Peer
import org.equeim.tremotesf.rpc.requests.torrentproperties.TorrentDetails
import org.equeim.tremotesf.torrentfile.TorrentFilesTree
import org.equeim.tremotesf.ui.Destination
import org.equeim.tremotesf.ui.Dimens
import org.equeim.tremotesf.ui.NavController
import org.equeim.tremotesf.ui.Pause
import org.equeim.tremotesf.ui.ShowRpcErrorsSnackbar
import org.equeim.tremotesf.ui.TorrentsRemoveDialog
import org.equeim.tremotesf.ui.components.TremotesfIconButtonWithTooltip
import org.equeim.tremotesf.ui.components.TremotesfScreenContentWithPlaceholder
import org.equeim.tremotesf.ui.components.TremotesfScrollableTopAppBar
import org.equeim.tremotesf.ui.components.TremotesfTopAppBarDefaults
import org.equeim.tremotesf.ui.utils.Utils

@Parcelize
data class TorrentPropertiesDestination(val torrentHashString: String) : Destination {
    @Composable
    override fun Content(navController: NavController) {
        val model = viewModel {
            TorrentPropertiesScreenViewModel(
                torrentHashString = torrentHashString,
                application = checkNotNull(get(APPLICATION_KEY)),
                savedStateHandle = createSavedStateHandle()
            )
        }
        if (model.shouldNavigateUp) {
            SideEffect(Unit) { navController.popBackStack() }
        }
        TorrentPropertiesScreen(
            navigateUp = navController::popBackStack,
            torrentDetails = model.torrentDetails.collectAsStateWithLifecycle(),

            torrentOperations = model.torrentOperations,

            filesTree = model.filesTree,
            filesTreeState = model.filesTreeState,

            peers = model.peers,

            quickReturnEnabled = model.quickReturnEnabled::value,

            backgroundRpcRequestsErrors = GlobalRpcClient.backgroundRpcRequestsErrors
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TorrentPropertiesScreen(
    navigateUp: () -> Unit,

    torrentDetails: State<RpcRequestState<TorrentDetails>>,

    torrentOperations: TorrentOperations,

    filesTree: TorrentFilesTree,
    filesTreeState: StateFlow<TorrentPropertiesScreenViewModel.FilesTreeState>,

    peers: StateFlow<RpcRequestState<List<Peer>>>,

    quickReturnEnabled: () -> Boolean,

    backgroundRpcRequestsErrors: ReceiveChannel<GlobalRpcClient.BackgroundRpcRequestError>
) {
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
    val pagerState = rememberPagerState { Tab.entries.size }

    val toolbarClicked = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    val snackbarHostState = remember { SnackbarHostState() }
    ShowRpcErrorsSnackbar(snackbarHostState, backgroundRpcRequestsErrors)

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            Column {
                val loadedTorrentDetails = remember {
                    derivedStateOf { (torrentDetails.value as? RpcRequestState.Loaded)?.response }
                }
                val loaded = remember { derivedStateOf { loadedTorrentDetails.value != null } }
                val title = remember { derivedStateOf { loadedTorrentDetails.value?.name } }
                TremotesfScrollableTopAppBar(
                    title = title.value.orEmpty(),
                    scrollBehavior = scrollBehavior,
                    navigateUp = navigateUp,
                    modifier = Modifier.clickable(interactionSource = null, indication = null) {
                        if (quickReturnEnabled()) {
                            toolbarClicked.tryEmit(Unit)
                        }
                    }
                ) {
                    if (loaded.value) {
                        TopAppBarMenuActions(
                            torrentDetails = loadedTorrentDetails,
                            torrentOperations = torrentOperations,
                        )
                    }
                }
                if (loaded.value) {
                    PrimaryTabRow(
                        selectedTabIndex = pagerState.currentPage,
                        containerColor = TremotesfTopAppBarDefaults.containerColor(),
                        divider = {}
                    ) {
                        val coroutineScope = rememberCoroutineScope()
                        for (tab in Tab.entries) {
                            Tab(
                                selected = pagerState.currentPage == tab.ordinal,
                                onClick = { coroutineScope.launch { pagerState.animateScrollToPage(tab.ordinal) } },
                                selectedContentColor = MaterialTheme.colorScheme.primary,
                                unselectedContentColor = TopAppBarDefaults.topAppBarColors().titleContentColor,
                                text = {
                                    Text(
                                        stringResource(
                                            when (tab) {
                                                Tab.Details -> R.string.details
                                                Tab.Files -> R.string.files
                                                Tab.Peers -> R.string.peers
                                            }
                                        )
                                    )
                                }
                            )
                        }
                    }
                }
            }
        },
        modifier = Modifier
            .imePadding()
            .nestedScroll(scrollBehavior.nestedScrollConnection)
    ) { innerPadding ->
        TremotesfScreenContentWithPlaceholder(
            requestState = torrentDetails.value,
            modifier = Modifier
                .fillMaxSize()
                .consumeWindowInsets(innerPadding),
            placeholdersModifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(Dimens.screenContentPadding()),
            content = { torrentDetails ->
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier
                        .fillMaxSize()
                        .consumeWindowInsets(innerPadding)
                ) { currentPage ->
                    val currentTab = Tab.entries[currentPage]
                    when (currentTab) {
                        Tab.Details -> DetailsTab(
                            innerPadding = innerPadding,
                            torrentDetails = torrentDetails,
                        )

                        Tab.Files -> FilesTab(
                            innerPadding = innerPadding,
                            filesTree = filesTree,
                            filesTreeState = filesTreeState,
                            toolbarClicked = toolbarClicked,
                        )

                        Tab.Peers -> PeersTab(
                            innerPadding = innerPadding,
                            peers = peers,
                            toolbarClicked = toolbarClicked,
                        )
                    }
                }
            }
        )
    }
}

@Composable
private fun TopAppBarMenuActions(
    torrentDetails: State<TorrentDetails?>,
    torrentOperations: TorrentOperations,
) {
    val paused = remember {
        derivedStateOf { torrentDetails.value?.status == TorrentStatus.Paused }
    }
    if (paused.value) {
        TremotesfIconButtonWithTooltip(Icons.Filled.PlayArrow, R.string.start) {
            torrentOperations.start()
        }
    } else {
        TremotesfIconButtonWithTooltip(Icons.Filled.Pause, R.string.pause) {
            torrentOperations.pause()
        }
    }

    val context = LocalContext.current
    TremotesfIconButtonWithTooltip(Icons.Filled.Share, R.string.share) {
        torrentDetails.value?.magnetLink?.let { Utils.shareTorrents(listOf(it), context) }
    }

    var showRemoveDialog: Boolean by rememberSaveable { mutableStateOf(false) }
    TremotesfIconButtonWithTooltip(Icons.Filled.Delete, R.string.remove) {
        showRemoveDialog = true
    }

    if (showRemoveDialog) {
        val hashString = torrentDetails.value?.hashString
        if (hashString != null) {
            TorrentsRemoveDialog(
                torrentHashStrings = listOf(hashString),
                removeTorrents = { _, deleteFiles ->
                    torrentOperations.remove(deleteFiles)
                    showRemoveDialog = false
                },
                onDismissRequest = { showRemoveDialog = false }
            )
        }
    }
}

private enum class Tab {
    Details,
    Files,
    Peers
}
