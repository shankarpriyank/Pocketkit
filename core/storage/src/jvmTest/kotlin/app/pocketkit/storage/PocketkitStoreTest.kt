package app.pocketkit.storage

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PocketkitStoreTest {
    private fun store(clock: () -> Long = { 1000L }): PocketkitStore {
        val file = File.createTempFile("pocketkit", ".preferences_pb").apply { delete(); deleteOnExit() }
        return PocketkitStore.create(file.absolutePath, clock)
    }

    @Test fun favouritesToggleAndKeepOrder() = runTest {
        val s = store()
        s.toggleFavourite("a"); s.toggleFavourite("b"); s.toggleFavourite("c"); s.toggleFavourite("b")
        assertEquals(listOf("a", "c"), s.state.first().favourites)
        s.setFavourites(listOf("c", "a", "c"))
        assertEquals(listOf("c", "a"), s.state.first().favourites)
    }

    @Test fun recentToolsMoveToTopAndCap() = runTest {
        var t = 0L
        val s = store { ++t }
        repeat(40) { s.markUsed("tool$it") }
        s.markUsed("tool5")
        val recent = s.state.first().recentTools
        assertEquals(PocketkitStore.MAX_RECENT_TOOLS, recent.size)
        assertEquals("tool5", recent.first().toolId)
        assertEquals(1, recent.count { it.toolId == "tool5" })
    }

    @Test fun recentSearchesDedupeIgnoringCase() = runTest {
        val s = store()
        s.addRecentSearch("compress"); s.addRecentSearch("Base64"); s.addRecentSearch("COMPRESS"); s.addRecentSearch("  ")
        assertEquals(listOf("COMPRESS", "Base64"), s.state.first().recentSearches)
    }

    @Test fun settingsRoundTrip() = runTest {
        val s = store()
        s.updateSettings { it.copy(theme = Theme.Dark, saveFolders = mapOf(SaveKind.Images to SaveFolder("content://x", "Camera"))) }
        val settings = s.state.first().settings
        assertEquals(Theme.Dark, settings.theme)
        assertEquals("Camera", settings.saveFolders[SaveKind.Images]?.label)
        assertTrue(settings.textSelectionTools.isNotEmpty())
    }

    @Test fun savedFilesStampTime() = runTest {
        val s = store { 42L }
        s.addSavedFile(SavedFile("a.png", 10, "qr-generator", locationLabel = "Pictures / Pocketkit"))
        assertEquals(42L, s.state.first().savedFiles.single().savedAt)
    }
}
