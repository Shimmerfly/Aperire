package com.dollchestra.aperire.data.parser

import java.util.concurrent.atomic.AtomicBoolean
import uniffi.aperire_core.initNativeRuntime

object NativeCoreRuntime {
    private const val EXPECTED_PROTOCOL_VERSION = 1u
    private val initialized = AtomicBoolean(false)

    fun initialize(isDebug: Boolean) {
        if (!initialized.compareAndSet(false, true)) return
        val versions = initNativeRuntime(isDebug)
        check(versions.protocolVersion == EXPECTED_PROTOCOL_VERSION) {
            "AperireCore protocol mismatch: expected $EXPECTED_PROTOCOL_VERSION, got ${versions.protocolVersion}"
        }
    }
}
