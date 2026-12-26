// SPDX-FileCopyrightText: 2017-2026 Alexey Rochev <equeim@gmail.com>
//
// SPDX-License-Identifier: GPL-3.0-or-later

package org.equeim.tremotesf.rpc

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

class PathsTest {
    @Test
    fun checkNormalize() {
        val testCases = mapOf(
            "" to "",
            "  " to "",
            "/" to "/",
            "//" to "/",
            "/home//foo/" to "/home/foo",
            " /home/fo  o// " to "/home/fo  o",
            """C:\home\foo""" to """C:\home\foo"""
        )
        for ((input, expected) in testCases) {
            assertEquals(expected, input.normalizePath())
        }
    }
}
