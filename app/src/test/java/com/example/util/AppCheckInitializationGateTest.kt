package com.example.util

import org.junit.Assert.*
import org.junit.Test

class AppCheckInitializationGateTest {
    @Test fun initiallyBlockedAndRetryAllowedAfterFailure() {
        val gate = AppCheckInitializationGate()
        assertFalse(gate.ready)
        assertFalse(gate.configure { false })
        assertFalse(gate.ready)
        assertTrue(gate.configure { true })
        assertTrue(gate.ready)
    }

    @Test fun successfulInstallationIsNotReplacedOnActivityRecreation() {
        val gate = AppCheckInitializationGate()
        assertTrue(gate.configure { true })
        assertTrue(gate.configure { error("Provider must not reinstall") })
    }
}
