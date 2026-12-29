package caller

import com.vincenthzr.locationspoofer.data.db.CollectionRouteRecord
import com.vincenthzr.locationspoofer.data.db.EnvironmentDao
import com.vincenthzr.locationspoofer.data.db.SavedRouteEntity
import org.junit.Assert.assertEquals
import java.lang.reflect.InvocationHandler
import java.lang.reflect.Proxy
import java.sql.DriverManager

// 只替代 Room 生成的事务和两张表的 INSERT。DAO 默认方法执行生产源码。
class SqlStore {
    private val db = DriverManager.getConnection("jdbc:sqlite::memory:")
    private val statement = db.createStatement()
    var committed: () -> Unit = {}
    var inserted: () -> Unit = {}
    var attempts = 0
    var batches = 0

    init {
        statement.execute("""CREATE TABLE saved_routes(id INTEGER PRIMARY KEY AUTOINCREMENT,
            name TEXT NOT NULL, pointsJson TEXT NOT NULL, timestamp INTEGER NOT NULL)""")
        statement.execute("INSERT INTO saved_routes VALUES(9,'original','[]',100)")
        statement.execute("CREATE TABLE collection_routes(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL)")
        statement.execute("INSERT INTO collection_routes VALUES(5,'seed')")
    }

    fun close() = db.close()

    fun collections() = buildList {
        statement.executeQuery("SELECT name FROM collection_routes ORDER BY id").use { rows ->
            while (rows.next()) add(rows.getString(1))
        }
    }

    fun failSecond() {
        statement.execute("""CREATE TRIGGER fail_second BEFORE INSERT ON saved_routes
            WHEN NEW.name='two' BEGIN SELECT RAISE(ABORT,'synthetic'); END""")
    }

    fun snapshot(): List<String> = buildList {
        statement.executeQuery("SELECT id,name,pointsJson,timestamp FROM saved_routes ORDER BY id").use { rows ->
            while (rows.next()) {
                if (rows.getString(2) == "original") {
                    assertEquals(9, rows.getInt(1))
                    assertEquals("[]", rows.getString(3))
                    assertEquals(100, rows.getInt(4))
                }
                add(rows.getString(2))
            }
        }
    }

    private fun insertRoute(route: SavedRouteEntity) {
        assertEquals(0L, route.id)
        attempts++
        val sql = "INSERT OR REPLACE INTO saved_routes(id,name,pointsJson,timestamp) VALUES (NULLIF(?,0),?,?,?)"
        db.prepareStatement(sql).use {
            it.setLong(1, route.id)
            it.setString(2, route.name)
            it.setString(3, route.pointsJson)
            it.setLong(4, route.timestamp)
            it.executeUpdate()
        }
        inserted()
    }

    private fun transaction(body: () -> Any?) {
        batches++
        db.autoCommit = false
        try {
            check(body() == Unit) { "JDBC 替身只支持同步完成的 DAO 调用" }
            db.commit()
        } catch (e: Throwable) {
            db.rollback()
            throw e
        } finally {
            db.autoCommit = true
        }
        committed()
    }

    private val type = EnvironmentDao::class.java
    val dao = Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { proxy, method, args ->
        when (method.name) {
            "importBackupRecords" -> transaction { InvocationHandler.invokeDefault(proxy, method, *args) }
            "insertCompleteCollectionRoute" -> InvocationHandler.invokeDefault(proxy, method, *args)
            "insertCollectionRoute" -> {
                val route = args[0] as CollectionRouteRecord
                assertEquals(0L, route.id)
                db.prepareStatement("INSERT INTO collection_routes(name) VALUES (?)").use {
                    it.setString(1, route.name)
                    it.executeUpdate()
                }
                statement.executeQuery("SELECT last_insert_rowid()").use { it.next(); it.getLong(1) }
            }
            "insertImportedSavedRoute" -> insertRoute(args[0] as SavedRouteEntity)
            else -> throw AssertionError("Unexpected DAO operation: ${method.name}")
        }
    } as EnvironmentDao
}
