package app.kicktv.data

import android.content.Context

/** Armazenamento simples chave/valor (SharedPreferences no app, memória nos testes). */
interface KeyValueStore {
    fun get(key: String): String?
    fun put(key: String, value: String)
}

class PrefsStore(context: Context) : KeyValueStore {
    private val prefs = context.getSharedPreferences("kicktv", Context.MODE_PRIVATE)
    override fun get(key: String): String? = prefs.getString(key, null)
    override fun put(key: String, value: String) {
        prefs.edit().putString(key, value).apply()
    }
}

class MemoryStore : KeyValueStore {
    private val map = mutableMapOf<String, String>()
    override fun get(key: String): String? = map[key]
    override fun put(key: String, value: String) {
        map[key] = value
    }
}

/** Lista de canais favoritos (só no aparelho), na ordem em que foram adicionados. */
class FavoritesStore(private val store: KeyValueStore) {

    fun all(): List<String> =
        store.get(KEY).orEmpty().split('\n').filter { it.isNotBlank() }

    fun contains(slug: String): Boolean = slug in all()

    /** Liga/desliga o favorito. Retorna true se ficou favorito. */
    fun toggle(slug: String): Boolean {
        val list = all().toMutableList()
        return if (list.remove(slug)) {
            save(list)
            false
        } else {
            list.add(slug)
            save(list)
            true
        }
    }

    /** Adiciona vários (ignora repetidos). Retorna quantos eram novos. */
    fun addAll(slugs: List<String>): Int {
        val list = all().toMutableList()
        var added = 0
        for (slug in slugs) {
            if (slug !in list && list.size < MAX) {
                list.add(slug)
                added++
            }
        }
        save(list)
        return added
    }

    private fun save(list: List<String>) = store.put(KEY, list.joinToString("\n"))

    companion object {
        private const val KEY = "favoritos"
        const val MAX = 100
    }
}

/** Qualidade máxima do vídeo. AUTO deixa o player escolher pela internet. */
enum class Quality(val label: String, val maxHeight: Int?) {
    AUTO("Automática", null),
    P1080("1080p", 1080),
    P720("720p", 720),
    P480("480p", 480),
    P360("360p", 360);

    fun next(): Quality = entries[(ordinal + 1) % entries.size]
}

class SettingsStore(private val store: KeyValueStore) {
    var quality: Quality
        get() = runCatching { Quality.valueOf(store.get("qualidade") ?: "") }.getOrDefault(Quality.AUTO)
        set(value) = store.put("qualidade", value.name)
}
