package com.vythera.vyxelapps.expressive.data.source

import org.junit.Assert.*
import org.junit.Test

class GitWorkshopSourceTest {
    private val url = "https://gitworkshop.dev/naddr1qq9kw6t5wahhy6mndphhqqgdwaehxw309ahx7uewd3hkcq3q5qydau2hjma6ngxkl2cyar74wzyjshvl65za5k5rl69264ar2exsxpqqqpmejfryfcu/tree/vnext/"

    @Test fun parsesPublishedRepositoryLinks() {
        val address = NostrRepoLinks.parse(url)!!
        assertEquals("gitworkshop", address.identifier)
        assertEquals(listOf("wss://nos.lol/"), address.relays)
        val npub = NostrRepoLinks.npub(address.pubkey)
        assertEquals("npub15qydau2hjma6ngxkl2cyar74wzyjshvl65za5k5rl69264ar2exs5cyejr", npub)
        assertEquals(address, NostrRepoLinks.parse("https://gitworkshop.dev/$npub/nos.lol/gitworkshop"))
        assertNull(NostrRepoLinks.parse(url.replace("ryfcu", "ryfcq")))
    }

    @Test fun verifiesSignedRepositoryAnnouncementAndRejectsTampering() {
        val event = NostrEvent(
            id = "13db013898f0c2e63d523213fd5f81f4201a90de183928580ac7d431524cd57c",
            pubkey = "bbb5dda0e15567979f0543407bdc2033d6f0bbb30f72512a981cfdb2f09e2747",
            createdAt = 1750455475,
            kind = 30617,
            tags = listOf(
                listOf("d", "ngit-repo-explorer"),
                listOf("r", "b540fe617eadbb92800999a4e57a91ad8cabd2f0", "euc"),
                listOf("name", "treegaze"),
                listOf("description", "Explore and browse files of Nostr-native Git repostiories"),
                listOf("clone", "https://relay.ngit.dev/npub1hw6amg8p24ne08c9gdq8hhpqx0t0pwanpae9z25crn7m9uy7yarse465gr/ngit-repo-explorer.git", "https://gitnostr.com/npub1hw6amg8p24ne08c9gdq8hhpqx0t0pwanpae9z25crn7m9uy7yarse465gr/ngit-repo-explorer.git"),
                listOf("web", "https://gitworkshop.dev/npub1hw6amg8p24ne08c9gdq8hhpqx0t0pwanpae9z25crn7m9uy7yarse465gr/relay.ngit.dev/ngit-repo-explorer"),
                listOf("relays", "wss://relay.ngit.dev", "wss://gitnostr.com", "wss://relay.damus.io", "wss://nos.lol", "wss://relay.nostr.band"),
                listOf("maintainers", "bbb5dda0e15567979f0543407bdc2033d6f0bbb30f72512a981cfdb2f09e2747"),
                listOf("alt", "git repository: treegaze"),
                listOf("blossoms", "https://relay.ngit.dev", "https://gitnostr.com"),
            ),
            content = "",
            sig = "85a496e2b8dd1495de814f2f13a9468a2b4d8403122b98f6189b975f5433ef3ee181b81c7605cdf98c0329b72807c512f9040f7f6360eaf97b2fca025f2ae506",
        )
        assertTrue(NostrRelay.verify(event))
        assertFalse(NostrRelay.verify(event.copy(content = "changed")))
        assertFalse(NostrRelay.verify(event.copy(sig = "0".repeat(128))))
    }
}
