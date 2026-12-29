package com.sailorkong.baduanjin

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow
import org.json.JSONArray
import org.json.JSONObject

data class Settings(
    val front: Boolean = false,
    val mirrored: Boolean = false,
    val rearZone: Ground = Ground(),
    val frontZone: Ground = Ground(),
    val lite: Boolean = false,
) {
    val zone
        get() = if (front) frontZone else rearZone

    fun withGround(value: Ground) = if (front) copy(frontZone = value) else copy(rearZone = value)

    val cameraTitle
        get() = if (front) "前置 · 镜像预览" else "后置 · 非镜像预览"

    val practiceTitle
        get() = if (mirrored) "镜像跟练" else "同侧跟练"
}

class Prefs(context: Context) {
    private val db = context.getSharedPreferences("practice", Context.MODE_PRIVATE)

    private fun ground(key: String) =
        runCatching {
                val xy = db.getString(key, null)!!.split(',').map { it.toFloat() }
                Ground(xy.chunked(2).map { P(it[0], it[1]) })
            }
            .getOrDefault(Ground())

    fun load() =
        Settings(
            db.getBoolean("front", false),
            db.getBoolean("mirror", false),
            ground("rearZone"),
            ground("frontZone"),
            db.getBoolean("lite", false),
        )

    fun save(s: Settings) {
        fun text(zone: Ground) = zone.vertices.joinToString(",") { "${it.x},${it.y}" }
        db.edit()
            .putBoolean("front", s.front)
            .putBoolean("mirror", s.mirrored)
            .putBoolean("lite", s.lite)
            .putString("rearZone", text(s.rearZone))
            .putString("frontZone", text(s.frontZone))
            .apply()
    }
}

@Entity(tableName = "results")
data class Entry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val created: Long,
    val courseId: Int,
    val duration: Long,
    val complete: Boolean,
    val mirror: Boolean,
    val front: Boolean,
    val model: String,
    val total: Float,
    val detail: String,
    val version: String = "1.0",
) {
    fun decode(): Summary {
        val o = JSONObject(detail)
        val list = o.getJSONArray("forms")
        val notes = o.getJSONArray("notes")
        return Summary(
            (0 until list.length()).map { i ->
                val r = list.getJSONArray(i)
                FormScore(
                    r.getInt(0),
                    r.getDouble(1).toFloat(),
                    r.getDouble(2).toFloat(),
                    r.getDouble(3).toFloat(),
                    r.getInt(4),
                    r.getInt(5),
                )
            },
            o.getDouble("coverage").toFloat(),
            (0 until notes.length()).map(notes::getString),
            o.getInt("missing"),
            o.getInt("uncertain"),
        )
    }

    companion object {
        fun from(
            course: Course,
            settings: Settings,
            duration: Long,
            complete: Boolean,
            model: String,
            result: Summary,
        ): Entry {
            val json =
                JSONObject().apply {
                    put("coverage", result.coverage.toDouble())
                    put("missing", result.missing)
                    put("uncertain", result.uncertain)
                    put("notes", JSONArray(result.notes.map { it.flip(settings.mirrored) }))
                    put(
                        "forms",
                        JSONArray().apply {
                            result.forms.forEach { s ->
                                put(
                                    JSONArray(
                                        listOf(
                                            s.form,
                                            s.total,
                                            s.shape,
                                            s.rhythm,
                                            s.matched,
                                            s.scheduled,
                                        )
                                    )
                                )
                            }
                        },
                    )
                }
            return Entry(
                created = System.currentTimeMillis(),
                courseId = course.id,
                duration = duration,
                complete = complete,
                mirror = settings.mirrored,
                front = settings.front,
                model = model,
                total = result.total,
                detail = json.toString(),
            )
        }
    }
}

@Dao
abstract class Results {
    @Query("SELECT * FROM results ORDER BY id DESC") abstract fun recent(): Flow<List<Entry>>

    @Insert protected abstract suspend fun insert(item: Entry)

    @Query("DELETE FROM results WHERE id NOT IN (SELECT id FROM results ORDER BY id DESC LIMIT 10)")
    protected abstract suspend fun trim()

    @Transaction
    open suspend fun record(item: Entry) {
        insert(item)
        trim()
    }
}

@Database(entities = [Entry::class], version = 1, exportSchema = true)
abstract class HistoryDb : RoomDatabase() {
    abstract fun results(): Results

    companion object {
        @Volatile private var instance: HistoryDb? = null

        fun open(context: Context): HistoryDb =
            instance
                ?: synchronized(this) {
                    instance
                        ?: Room.databaseBuilder(
                                context.applicationContext,
                                HistoryDb::class.java,
                                "sessions.db",
                            )
                            .build()
                            .also { instance = it }
                }
    }
}
