package android.content

import java.io.IOException

class Context(private val prefs: SharedPreferences) {
    companion object { const val MODE_PRIVATE = 0 }
    fun getSharedPreferences(name: String, mode: Int): SharedPreferences {
        check(name == "app_settings" && mode == MODE_PRIVATE)
        return prefs
    }
}

// disk 只是第二份内存快照。写入失败时同进程仍可读到新值，不能以读回代替检查 commit()。
class SharedPreferences {
    val disk = mutableMapOf<String, Any>(
        "saved_locations" to """[{"name":"original","lat":1,"lng":2,"sourceLocationId":42}]""",
        "app_coordinate_systems" to """{"existing":"A","kept":"C"}"""
    )
    val memory = disk.toMutableMap()
    var persistent = true
    var throwOnWrite = false
    var applies = 0
    var commits = 0
    var keyWrites = 0
    var onRead: (String) -> Unit = {}
    var onPut: () -> Unit = {}

    fun getString(key: String, default: String?): String? {
        onRead(key)
        return memory[key] as String? ?: default
    }

    fun getInt(key: String, default: Int) = memory[key] as Int? ?: default
    fun getBoolean(key: String, default: Boolean) = memory[key] as Boolean? ?: default
    fun edit() = Editor()

    inner class Editor {
        private val values = mutableMapOf<String, Any>()
        private fun put(key: String, value: Any) = also {
            values[key] = value
            onPut()
        }
        fun putBoolean(key: String, value: Boolean) = put(key, value)
        fun putString(key: String, value: String) = put(key, value)
        fun putInt(key: String, value: Int) = put(key, value)

        private fun write(): Boolean {
            if (throwOnWrite) throw IOException("synthetic")
            keyWrites += values.keys.count { it.endsWith("_api_key") || it.endsWith("_api_token") }
            memory.putAll(values)
            if (persistent) disk.putAll(values)
            return persistent
        }

        fun apply() { applies++; write() }
        fun commit(): Boolean { commits++; return write() }
    }
}
