package com.carcast.mirror.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReceiverPairingUiTest {
    @Test
    fun showsCodeWhenReceiverIsReadyAndWaitingForSender() {
        val state = ReceiverUiState(active = true, pairingCode = "123456", status = "Ready to receive")
        assertTrue(state.showsStandalonePairingCode())
    }

    @Test
    fun hidesStandaloneCodeWhenApprovalCardOwnsTheCode() {
        val state = ReceiverUiState(
            active = true,
            pairingCode = "123456",
            status = "Approval required",
            pendingSender = "CarCast phone",
            pendingSas = "123456"
        )
        assertFalse(state.showsStandalonePairingCode())
    }

    @Test
    fun hidesCodeWhenStoppedConnectedOrNotYetReady() {
        assertFalse(ReceiverUiState(pairingCode = "123456").showsStandalonePairingCode())
        assertFalse(ReceiverUiState(active = true, pairingCode = "123456", status = "Starting").showsStandalonePairingCode())
        assertFalse(ReceiverUiState(active = true, pairingCode = "123456", status = "Connected").showsStandalonePairingCode())
    }

    @Test
    fun doesNotShowMalformedCode() {
        val state = ReceiverUiState(active = true, pairingCode = "12-456", status = "Ready to receive")
        assertFalse(state.showsStandalonePairingCode())
    }

    @Test
    fun pairingUriRoundTripsHostPortSasAndFriendlyName() {
        val state = ReceiverUiState(
            active = true,
            pairingCode = "654321",
            port = 51234,
            localAddress = "192.168.43.1",
            status = "Ready to receive",
            friendlyName = "Car Head Unit"
        )
        val uri = state.pairingUri()
        assertNotNull(uri)
        val decoded = ReceiverPairingLink.decode(uri!!)
        assertNotNull(decoded)
        assertEquals("192.168.43.1", decoded!!.host)
        assertEquals(51234, decoded.port)
        assertEquals("654321", decoded.sas)
        assertEquals("Car Head Unit", decoded.name)
    }

    @Test
    fun pairingLinkRejectsInvalidSchemesPortsOrCodes() {
        assertNull(ReceiverPairingLink.decode("http://192.168.1.5:49152"))
        assertNull(ReceiverPairingLink.decode("carcast://pair?host=192.168.1.5&port=99999&sas=123456"))
        assertNull(ReceiverPairingLink.decode("carcast://pair?host=192.168.1.5&port=49152&sas=123"))
        assertNull(ReceiverPairingLink.decode("carcast://pair?host=bad host!&port=49152&sas=123456"))
    }
}
