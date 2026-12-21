package com.iss.antiintrusion

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

data class DomainLog(val name: String, val blocked: Boolean)

object State {
    val vpnOn = MutableStateFlow(false)
    val watchOn = MutableStateFlow(false)
    val blocked = MutableStateFlow(0)
    val events = MutableStateFlow<List<String>>(emptyList())
    val domains = MutableStateFlow<List<DomainLog>>(emptyList())

    fun log(e: String) = events.update { (listOf(e) + it).take(30) }
    fun logDomain(name: String, isBlocked: Boolean) {
        if (isBlocked) blocked.update { it + 1 }
        domains.update { (listOf(DomainLog(name, isBlocked)) + it).take(150) }
    }
}
