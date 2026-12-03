package dev.crossbeat.wear.link

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Coarse link state for consumers outside link/ (complications, extras). Published by spec 002. */
enum class LinkSummary { NOT_PAIRED, DISCONNECTED, CONNECTING, CONNECTED }

object LinkStatusBus {
    private val _summary = MutableStateFlow(LinkSummary.NOT_PAIRED)
    val summary: StateFlow<LinkSummary> = _summary

    fun publish(summary: LinkSummary) {
        _summary.value = summary
    }
}
