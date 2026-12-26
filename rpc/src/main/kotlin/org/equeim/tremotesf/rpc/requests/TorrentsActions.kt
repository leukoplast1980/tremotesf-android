// SPDX-FileCopyrightText: 2017-2026 Alexey Rochev <equeim@gmail.com>
//
// SPDX-License-Identifier: GPL-3.0-or-later

package org.equeim.tremotesf.rpc.requests

import org.equeim.tremotesf.rpc.RpcClient
import org.equeim.tremotesf.rpc.RpcRequestError

/**
 * @throws RpcRequestError
 */
suspend fun RpcClient.startTorrents(ids: Set<Int>) {
    // rqbit returns error when starting torrent that is already started
    getTorrentsList().filter { it.id in ids && it.status != TorrentStatus.Downloading && it.status != TorrentStatus.Seeding }
        .forEach { performTorrentAction(it.hashString, "start") }
}

/**
 * @throws RpcRequestError
 */
suspend fun RpcClient.pauseTorrents(ids: Set<Int>) {
    // rqbit returns error when pausing torrent that is already paused
    getTorrentsList().filter { it.id in ids && it.status != TorrentStatus.Paused }
        .forEach { performTorrentAction(it.hashString, "pause") }
}

/**
 * @throws RpcRequestError
 */
suspend fun RpcClient.removeTorrents(hashStrings: List<String>, deleteFiles: Boolean) {
    hashStrings.forEach { performTorrentAction(it, if (deleteFiles) "delete" else "forget") }
}

internal suspend fun RpcClient.performTorrentAction(hashString: String, action: String) {
    performRequest<Unit>("torrents/$hashString/$action", body = EMPTY_REQUEST_BODY)
}
