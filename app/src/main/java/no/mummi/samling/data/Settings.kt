package no.mummi.samling.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Models offered for recognition. Ids are the exact API model strings. */
enum class AiModel(val id: String) {
    Haiku("claude-haiku-5-5"),
    Sonnet("claude-sonnet-5-5"),
    Opus("claude-opus-5-5"),
}

/** UI language. English is the default; the Norwegian strings live in values-nb. */
enum class AppLanguage(val tag: String) {
    English("en"),
    Norwegian("nb");

    companion object {
        fun from(name: String?): AppLanguage = entries.firstOrNull { it.name == name } ?: English
    }
}

/** Colour source. Dynamic follows the phone's wallpaper (Material You); the others are fixed palettes. */
enum class AppColors { Dynamic, MoominBlue, MoominGreen, MoominRose }

/** Light/dark: follow the phone or force one. */
enum class Appearance { System, Light, Dark }

/** Which picture the collection lists show: the user's own photo or the catalog picture. */
enum class ListPictures { Own, Catalog }

/** How the collection is laid out on the front page. */
enum class ViewMode { Grid, List, Gallery }

/** Order of the Collection list: name A–Z, newest added first, or oldest year first. */
enum class CollectionSort { Name, RecentlyAdded, Year }

/**
 * [bundledKey] is a key shipped inside the app (assets/api-key.txt, not in the repository). The user's own
 * key, if saved, takes precedence; without either, AI features report "no key".
 */
class Settings(context: Context, private val secrets: SecretStore, private val bundledKey: String? = null) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private val _hasOwnKey = MutableStateFlow(secrets.get() != null)
    /** True when the user saved their own key (overrides the built-in one). */
    val hasOwnKey: StateFlow<Boolean> = _hasOwnKey

    /** True when the app ships with a key. */
    val hasBuiltInKey: Boolean get() = bundledKey != null

    private val _hasKey = MutableStateFlow(secrets.get() != null || bundledKey != null)
    /** True when some key is available, own or built in. */
    val hasKey: StateFlow<Boolean> = _hasKey

    private val _model = MutableStateFlow(
        runCatching { AiModel.valueOf(prefs.getString("model", null) ?: "") }.getOrDefault(AiModel.Opus)
    )
    val model: StateFlow<AiModel> = _model

    private fun hintOf(key: String?): String? = key?.takeIf { it.length > 8 }?.let { "…" + it.takeLast(4) }

    /** Last four characters of the stored key, for showing which key is saved (never the key itself). */
    private val _keyHint = MutableStateFlow(hintOf(secrets.get()))
    val keyHint: StateFlow<String?> = _keyHint

    /** Monthly cap on AI lookups; protects the key owner's bill. */
    val budget = LookupBudget(object : BudgetStorage {
        override fun getInt(key: String, default: Int) = prefs.getInt(key, default)
        override fun putInt(key: String, value: Int) { prefs.edit().putInt(key, value).apply(); _budgetTick.value++ }
    })
    private val _budgetTick = MutableStateFlow(0)
    /** Changes whenever the limit or the count changes, so the UI can re-read [budget]. */
    val budgetTick: StateFlow<Int> = _budgetTick

    private val _language = MutableStateFlow(AppLanguage.from(prefs.getString("language", null)))
    val language: StateFlow<AppLanguage> = _language

    /** Saves the language; the caller recreates the activity so the new strings are loaded. */
    fun setLanguage(language: AppLanguage) {
        prefs.edit().putString("language", language.name).apply()
        _language.value = language
    }

    private val _colors = MutableStateFlow(
        runCatching { AppColors.valueOf(prefs.getString("colors", null) ?: "") }.getOrDefault(AppColors.Dynamic)
    )
    val colors: StateFlow<AppColors> = _colors
    fun setColors(c: AppColors) { prefs.edit().putString("colors", c.name).apply(); _colors.value = c }

    private val _appearance = MutableStateFlow(
        runCatching { Appearance.valueOf(prefs.getString("appearance", null) ?: "") }.getOrDefault(Appearance.System)
    )
    val appearance: StateFlow<Appearance> = _appearance
    fun setAppearance(a: Appearance) { prefs.edit().putString("appearance", a.name).apply(); _appearance.value = a }

    private val _listPictures = MutableStateFlow(
        runCatching { ListPictures.valueOf(prefs.getString("list_pictures", null) ?: "") }.getOrDefault(ListPictures.Catalog)
    )
    val listPictures: StateFlow<ListPictures> = _listPictures
    fun setListPictures(p: ListPictures) { prefs.edit().putString("list_pictures", p.name).apply(); _listPictures.value = p }

    private val _viewMode = MutableStateFlow(
        runCatching { ViewMode.valueOf(prefs.getString("view_mode", null) ?: "") }.getOrDefault(ViewMode.List)
    )
    val viewMode: StateFlow<ViewMode> = _viewMode

    fun setViewMode(mode: ViewMode) {
        prefs.edit().putString("view_mode", mode.name).apply()
        _viewMode.value = mode
    }

    private val _collectionSort = MutableStateFlow(
        runCatching { CollectionSort.valueOf(prefs.getString("collection_sort", null) ?: "") }.getOrDefault(CollectionSort.Name)
    )
    val collectionSort: StateFlow<CollectionSort> = _collectionSort
    fun setCollectionSort(sort: CollectionSort) { prefs.edit().putString("collection_sort", sort.name).apply(); _collectionSort.value = sort }

    private val _userName = MutableStateFlow(prefs.getString("user_name", null)?.takeIf { it.isNotBlank() })
    /** The person using this phone; stamped on items they add so a shared collection shows who added what. */
    val userName: StateFlow<String?> = _userName
    fun setUserName(name: String) {
        val clean = name.trim().take(40).ifEmpty { null }
        prefs.edit().putString("user_name", clean).apply()
        _userName.value = clean
    }

    private val _nameAsked = MutableStateFlow(prefs.getBoolean("name_asked", false))
    /** True once the start-up "what is your name" question was answered or skipped, so it is only asked once. */
    val nameAsked: StateFlow<Boolean> = _nameAsked
    fun markNameAsked() { prefs.edit().putBoolean("name_asked", true).apply(); _nameAsked.value = true }

    /** Items the user has checked (type and catalog match) in the review (per phone). */
    fun typeReviewed(): Set<String> = prefs.getStringSet("item_reviewed", emptySet()).orEmpty().toSet()
    fun markTypeReviewed(id: String) { prefs.edit().putStringSet("item_reviewed", typeReviewed() + id).apply() }

    fun apiKey(): String? = secrets.get() ?: bundledKey

    fun setApiKey(key: String?) {
        secrets.put(key?.trim())
        _hasOwnKey.value = secrets.get() != null
        _hasKey.value = secrets.get() != null || bundledKey != null
        _keyHint.value = hintOf(secrets.get())
    }

    fun setModel(model: AiModel) {
        prefs.edit().putString("model", model.name).apply()
        _model.value = model
    }
}
