// SPDX-FileCopyrightText: 2017-2026 Alexey Rochev <equeim@gmail.com>
//
// SPDX-License-Identifier: GPL-3.0-or-later

package org.equeim.tremotesf.rpc.requests

import org.equeim.tremotesf.rpc.RpcClient
import org.equeim.tremotesf.rpc.RpcRequestError

/**
 * @return Existing torrents
 * @throws RpcRequestError
 */
suspend fun RpcClient.checkIfTorrentsExist(hashStrings: List<String>): List<Torrent> =
    getTorrentsList().filter { torrent -> hashStrings.any { it.equals(torrent.hashString, ignoreCase = true) } }
