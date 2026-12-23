package com.ubayanda.spool.boost

import org.junit.Assert.assertEquals
import org.junit.Test

class BlockListTest {
    private fun user(pkg: String, uid: Int) = Candidate(pkg, uid, false)
    private fun system(pkg: String, uid: Int) = Candidate(pkg, uid, true)

    private fun names(apps: List<Candidate>, vpn: Set<String> = emptySet()) =
        BlockList.blockable(apps, "com.ubayanda.spool", vpn).map { it.pkg }

    @Test fun userAppsAndKnownSystemAppsAreBlockable() {
        val apps = listOf(
            user("com.whatsapp", 10100),
            system("com.google.android.youtube", 10101),
            system("com.android.settings", 1000),
            system("com.samsung.android.dialer", 10102),
        )
        assertEquals(listOf("com.whatsapp", "com.google.android.youtube"), names(apps))
    }

    @Test fun essentialsSpoolAndVpnAppsAreNeverBlockable() {
        val apps = listOf(
            user("com.ubayanda.spool", 10100),
            user("moe.shizuku.privileged.api", 10101),
            user("com.example.vpn", 10102),
            user("com.example.chat", 10103),
        )
        assertEquals(listOf("com.example.chat"), names(apps, setOf("com.example.vpn")))
    }

    @Test fun anAppSharingAUserIdWithAProtectedOneIsLeftAlone() {
        val apps = listOf(user("com.example.vpn", 10100), user("com.example.twin", 10100))
        assertEquals(emptyList<String>(), names(apps, setOf("com.example.vpn")))
    }

    @Test fun unsafeNamesAreDropped() {
        assertEquals(emptyList<String>(), names(listOf(user("bad; reboot", 10100))))
    }

    @Test fun sessionLeavesOutTheGameAndKeptApps() {
        val apps = listOf(user("game", 10100), user("com.discord", 10101), user("com.whatsapp", 10102))
        assertEquals(listOf("com.whatsapp"), BlockList.forSession(apps, "game", setOf("com.discord")))
    }
}
