package com.ishar.mangahero.ui

import com.ishar.mangahero.data.MangaCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * Pins the 1.10.1 crash fix: navigation renders from an immutable
 * destination snapshot, and every destination owns a distinct lazy-state
 * key so AnimatedContent's outgoing/incoming copies never attach the same
 * LazyListState/LazyGridState twice. Written only — the suite cannot
 * execute on the build machine.
 */
class NavigationSnapshotTest {
    private fun select(
        tools: Boolean = false,
        missing: Boolean = false,
        favorites: Boolean = false,
        seriesIdentity: String? = null,
        provider: String? = null,
        category: MangaCategory? = null,
        tab: HomeTab = HomeTab.Home,
        recentImports: Boolean = false
    ) = selectNavigationDestination(tools, missing, favorites, seriesIdentity, provider, category, tab, recentImports)

    @Test
    fun priority_matches_the_old_destination_order() {
        assertEquals(
            NavigationDestination.Tools,
            select(tools = true, missing = true, favorites = true, seriesIdentity = "title:a")
        )
        assertEquals(
            NavigationDestination.MissingChapters,
            select(missing = true, favorites = true, seriesIdentity = "title:a")
        )
        assertEquals(
            NavigationDestination.Favorites,
            select(favorites = true, seriesIdentity = "title:a")
        )
        assertEquals(
            NavigationDestination.RecentImports,
            select(recentImports = true, seriesIdentity = "title:a")
        )
        assertEquals(
            NavigationDestination.Detail("title:a"),
            select(seriesIdentity = "title:a", provider = "p", category = MangaCategory.Manga)
        )
        assertEquals(
            NavigationDestination.Provider("p"),
            select(provider = "p", category = MangaCategory.Manga)
        )
        assertEquals(
            NavigationDestination.Category(MangaCategory.Manga),
            select(category = MangaCategory.Manga, tab = HomeTab.Library)
        )
        assertEquals(NavigationDestination.Tab(HomeTab.History), select(tab = HomeTab.History))
    }

    @Test
    fun snapshot_captures_identity_not_live_state() {
        // The snapshot taken when navigation starts must keep naming the
        // outgoing destination even after live state has moved on — that is
        // what stops both transition copies rendering the new screen.
        val outgoing = select(tab = HomeTab.Home)
        val incoming = select(category = MangaCategory.Manga)
        assertEquals(NavigationDestination.Tab(HomeTab.Home), outgoing)
        assertEquals(NavigationDestination.Category(MangaCategory.Manga), incoming)
        assertNotEquals(outgoing.stateKey, incoming.stateKey)
    }

    @Test
    fun same_type_destinations_have_distinct_state_keys() {
        assertNotEquals(
            select(seriesIdentity = "title:a").stateKey,
            select(seriesIdentity = "title:b").stateKey
        )
        assertNotEquals(
            select(category = MangaCategory.Manga).stateKey,
            select(category = MangaCategory.Manhwa).stateKey
        )
        assertNotEquals(
            select(provider = "a").stateKey,
            select(provider = "b").stateKey
        )
        assertNotEquals(
            select(tab = HomeTab.Home).stateKey,
            select(tab = HomeTab.Library).stateKey
        )
    }

    @Test
    fun all_destination_kinds_have_distinct_state_keys() {
        val keys = listOf(
            select(tools = true),
            select(missing = true),
            select(favorites = true),
            select(recentImports = true),
            select(seriesIdentity = "title:a"),
            select(provider = "p"),
            select(category = MangaCategory.Manga),
            select(tab = HomeTab.Home),
            select(tab = HomeTab.Library),
            select(tab = HomeTab.History)
        ).map { it.stateKey }
        assertEquals(keys.size, keys.toSet().size)
    }
}
