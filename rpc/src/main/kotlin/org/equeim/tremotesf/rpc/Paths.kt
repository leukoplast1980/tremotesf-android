// SPDX-FileCopyrightText: 2017-2026 Alexey Rochev <equeim@gmail.com>
//
// SPDX-License-Identifier: GPL-3.0-or-later

package org.equeim.tremotesf.rpc

fun String.normalizePath(): String {
    val normalized = trim().replace(REPEATING_SEPARATORS_REGEX, "/")
    return if (normalized.length > 1) normalized.removeSuffix("/") else normalized
}

private val REPEATING_SEPARATORS_REGEX = Regex("//+")
