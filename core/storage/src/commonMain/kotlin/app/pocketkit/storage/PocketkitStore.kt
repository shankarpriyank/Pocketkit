package app.pocketkit.storage

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okio.Path.Companion.toPath

/**
 * Everything Pocketkit remembers: favourites, recent tools and searches, the names and sizes of
 * files you saved (never the files), and settings. Nothing else is stored.
 */
class PocketkitStore(private val dataStore: DataStore<Preferences>, private val now: () -> Long) {

    val state: Flow<StoreState> = dataStore.data.map { prefs ->
        StoreState(
            favourites = prefs.decode(FAVOURITES) ?: emptyList(),
            recentTools = prefs.decode(RECENT_TOOLS) ?: emptyList(),
            recentSearches = prefs.decode(RECENT_SEARCHES) ?: emptyList(),
            savedFiles = prefs.decode(SAVED_FILES) ?: emptyList(),
            settings = prefs.decode(SETTINGS) ?: Settings(),
        )
    }.distinctUntilChanged()

    suspend fun toggleFavourite(toolId: String) = update(FAVOURITES, emptyList<String>()) { list ->
        if (toolId in list) list - toolId else list + toolId
    }

    suspend fun setFavourites(ids: List<String>) = update(FAVOURITES, emptyList<String>()) { ids.distinct() }

    suspend fun markUsed(toolId: String) = update(RECENT_TOOLS, emptyList<RecentTool>()) { list ->
        (listOf(RecentTool(toolId, now())) + list.filterNot { it.toolId == toolId }).take(MAX_RECENT_TOOLS)
    }

    suspend fun clearRecentTools() = update(RECENT_TOOLS, emptyList<RecentTool>()) { emptyList() }

    suspend fun addRecentSearch(query: String) {
        val q = query.trim()
        if (q.isEmpty()) return
        update(RECENT_SEARCHES, emptyList<String>()) { list ->
            (listOf(q) + list.filterNot { it.equals(q, ignoreCase = true) }).take(MAX_RECENT_SEARCHES)
        }
    }

    suspend fun clearRecentSearches() = update(RECENT_SEARCHES, emptyList<String>()) { emptyList() }

    suspend fun addSavedFile(file: SavedFile) = update(SAVED_FILES, emptyList<SavedFile>()) { list ->
        (listOf(file.copy(savedAt = if (file.savedAt == 0L) now() else file.savedAt)) + list).take(MAX_SAVED_FILES)
    }

    suspend fun clearSavedFiles() = update(SAVED_FILES, emptyList<SavedFile>()) { emptyList() }

    suspend fun updateSettings(change: (Settings) -> Settings) = update(SETTINGS, Settings(), change)

    private suspend inline fun <reified T> update(key: Preferences.Key<String>, default: T, crossinline change: (T) -> T) {
        dataStore.edit { prefs ->
            val current = prefs[key]?.let { runCatching { json.decodeFromString<T>(it) }.getOrNull() } ?: default
            prefs[key] = json.encodeToString(change(current))
        }
    }

    private inline fun <reified T> Preferences.decode(key: Preferences.Key<String>): T? =
        this[key]?.let { runCatching { json.decodeFromString<T>(it) }.getOrNull() }

    companion object {
        const val MAX_RECENT_TOOLS = 30
        const val MAX_RECENT_SEARCHES = 8
        const val MAX_SAVED_FILES = 100

        private val FAVOURITES = stringPreferencesKey("favourites")
        private val RECENT_TOOLS = stringPreferencesKey("recent_tools")
        private val RECENT_SEARCHES = stringPreferencesKey("recent_searches")
        private val SAVED_FILES = stringPreferencesKey("saved_files")
        private val SETTINGS = stringPreferencesKey("settings")

        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

        /** Opens the store at [path], an absolute path ending in `.preferences_pb`. Create one per process. */
        fun create(path: String, now: () -> Long): PocketkitStore =
            PocketkitStore(PreferenceDataStoreFactory.createWithPath(produceFile = { path.toPath() }), now)
    }
}

data class StoreState(
    val favourites: List<String> = emptyList(),
    val recentTools: List<RecentTool> = emptyList(),
    val recentSearches: List<String> = emptyList(),
    val savedFiles: List<SavedFile> = emptyList(),
    val settings: Settings = Settings(),
)

@Serializable
data class RecentTool(val toolId: String, val usedAt: Long)

/** A file you saved: its name, size and the tool that made it. Never the file itself. */
@Serializable
data class SavedFile(
    val name: String,
    val sizeBytes: Long,
    val toolId: String,
    val savedAt: Long = 0,
    /** Where it went, as shown to you: "Pictures / Pocketkit". */
    val locationLabel: String,
    /** Platform address of the saved file, to open it again. */
    val uri: String? = null,
)

@Serializable
enum class Theme { System, Light, Dark }

/** The four kinds of file Save sorts into folders. */
@Serializable
enum class SaveKind { Images, Documents, Media, Other }

@Serializable
data class SaveFolder(val uri: String, val label: String)

@Serializable
data class WidgetConfig(val toolIds: List<String>, val showSearch: Boolean = true)

@Serializable
data class Settings(
    val theme: Theme = Theme.System,
    val askWhereToSave: Boolean = true,
    /** Folders picked once with the system folder picker; a missing kind uses the default MediaStore folder. */
    val saveFolders: Map<SaveKind, SaveFolder> = emptyMap(),
    /** Tool ids offered in Android's text-selection menu, at most three. */
    val textSelectionTools: List<String> = listOf("case-converter", "word-counter", "base64"),
    /** The tool the Quick Settings tile opens. */
    val tileToolId: String = "qr-generator",
    /** Home-screen widget setups by widget id. */
    val widgets: Map<Int, WidgetConfig> = emptyMap(),
    val welcomeDone: Boolean = false,
    val notificationsAsked: Boolean = false,
)
