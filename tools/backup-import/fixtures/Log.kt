package android.util

object Log {
    fun w(tag: String, msg: String) {
        if (tag != "BackupImport" || "synthetic" in msg) throw AssertionError("Unexpected import log")
    }
}
