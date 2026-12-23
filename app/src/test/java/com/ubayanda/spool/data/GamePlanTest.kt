package com.ubayanda.spool.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GamePlanTest {
    private val scaled = Profile(BoostMode.COMPETITIVE, scale = 70)

    private fun plan(profile: Profile, previous: String? = null, boot: Int = 1) =
        planGameMode("a.game", profile, previous, boot, true)

    @Test fun untouchedBalancedGameIsLeftAlone() {
        val p = plan(Profile(BoostMode.BALANCED))
        assertTrue(p.commands.isEmpty())
        assertNull(p.signature)
    }

    @Test fun competitiveWithoutOverrideDoesNotRestart() {
        val p = plan(Profile())
        assertEquals(listOf("cmd game mode performance a.game"), p.commands)
        assertEquals(false, p.restart)
    }

    @Test fun secondLaunchDoesNothing() {
        val first = plan(scaled)
        assertEquals(true, first.restart)
        val second = plan(scaled, first.signature)
        assertTrue(second.commands.isEmpty())
        assertEquals(false, second.restart)
    }

    @Test fun rebootSendsSettingsAgain() {
        val first = plan(scaled)
        assertTrue(plan(scaled, first.signature, boot = 2).commands.isNotEmpty())
    }

    @Test fun removingScaleResetsAndRestarts() {
        val p = plan(Profile(), plan(scaled).signature)
        assertEquals("cmd game reset a.game", p.commands.first())
        assertEquals(true, p.restart)
    }

    @Test fun batteryOverrideUsesModeThree() {
        val p = plan(Profile(BoostMode.BATTERY, scale = 80, fps = 30))
        assertEquals("cmd game set --mode 3 --downscale 0.8 --fps 30 a.game", p.commands.first())
        assertEquals("cmd game mode battery a.game", p.commands.last())
    }

    @Test fun balancedIgnoresScale() {
        assertEquals(false, Profile(BoostMode.BALANCED, scale = 50).hasOverride)
    }

    @Test fun profilesChooseDeviceTweaks() {
        assertTrue(Profile(BoostMode.COMPETITIVE).allows(Option.REFRESH))
        assertEquals(false, Profile(BoostMode.BALANCED).allows(Option.REFRESH))
        assertEquals(false, Profile(BoostMode.BATTERY).allows(Option.KILL_APPS))
        assertTrue(Profile(BoostMode.BATTERY).allows(Option.DND))
    }
}
