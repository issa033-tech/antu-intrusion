package com.iss.antiintrusion

import kotlinx.coroutines.flow.MutableStateFlow

object State {
    val vpnOn = MutableStateFlow(false)
    val watchOn = MutableStateFlow(false)
    val blocked = MutableStateFlow(0)
    val events = MutableStateFlow<List<String>>(emptyList())
    fun log(e: String) { events.value = (listOf(e) + events.value).take(30) }
}
