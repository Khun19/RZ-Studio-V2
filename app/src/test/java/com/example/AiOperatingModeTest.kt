package com.example

import com.example.privacy.AiModeRouter
import com.example.privacy.AiOperatingMode
import com.example.privacy.AiRouteDecision
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AiOperatingModeTest {

    @Test
    fun readmeOperatingModesAreAvailable() {
        assertEquals(
            listOf("AUTO", "CLOUD", "LOCAL_ONLY"),
            AiOperatingMode.entries.map { it.name }
        )
    }

    @Test
    fun localOnly_neverRoutesToCloud_evenWhenCloudIsUsable() {
        assertEquals(
            AiRouteDecision.OnDevice,
            AiModeRouter.resolve(AiOperatingMode.LOCAL_ONLY, cloudConfigured = true, networkAvailable = true)
        )
    }

    @Test
    fun auto_usesCloudWhenConfiguredAndOnline() {
        assertEquals(
            AiRouteDecision.CloudWithConsent,
            AiModeRouter.resolve(AiOperatingMode.AUTO, cloudConfigured = true, networkAvailable = true)
        )
    }

    @Test
    fun auto_fallsBackOnDeviceWhenCloudIsNotUsable() {
        assertEquals(
            AiRouteDecision.OnDevice,
            AiModeRouter.resolve(AiOperatingMode.AUTO, cloudConfigured = true, networkAvailable = false)
        )
        assertEquals(
            AiRouteDecision.OnDevice,
            AiModeRouter.resolve(AiOperatingMode.AUTO, cloudConfigured = false, networkAvailable = true)
        )
    }

    @Test
    fun cloudMode_requiresProviderConfigurationAndNetwork() {
        assertEquals(
            AiRouteDecision.CloudWithConsent,
            AiModeRouter.resolve(AiOperatingMode.CLOUD, cloudConfigured = true, networkAvailable = true)
        )
        // Cloud mode must report unavailability instead of silently using on-device results.
        assertEquals(
            AiRouteDecision.CloudUnavailable,
            AiModeRouter.resolve(AiOperatingMode.CLOUD, cloudConfigured = true, networkAvailable = false)
        )
        assertEquals(
            AiRouteDecision.CloudUnavailable,
            AiModeRouter.resolve(AiOperatingMode.CLOUD, cloudConfigured = false, networkAvailable = true)
        )
    }

    @Test
    fun cloudUnavailableMessage_isLocalizedAndNonEmpty() {
        val english = AiModeRouter.cloudUnavailableMessage(isBurmeseUi = false)
        val burmese = AiModeRouter.cloudUnavailableMessage(isBurmeseUi = true)
        assertTrue(english.contains("Cloud AI"))
        assertTrue(burmese.contains("Cloud AI"))
        assertTrue(english != burmese)
    }
}
