package com.iss.antiintrusion

import android.content.Context

object Blocklist {
    private var set: Set<String> = emptySet()

    fun load(ctx: Context) {
        set = ctx.assets.open("blocklist.txt").bufferedReader().readLines()
            .map { it.trim().lowercase() }.filter { it.isNotEmpty() && !it.startsWith("#") }.toSet()
    }

    fun isBlocked(name: String): Boolean {
        var d = name.lowercase().trimEnd('.')
        while (true) {
            if (d in set) return true
            val i = d.indexOf('.')
            if (i < 0) return false
            d = d.substring(i + 1)
        }
    }
}
