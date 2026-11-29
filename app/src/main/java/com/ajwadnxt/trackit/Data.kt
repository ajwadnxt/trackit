package com.ajwadnxt.trackit

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

/** An exam / project / life area, e.g. "JEE Main", "Gym", "Finance". */
@Entity data class Space(@PrimaryKey(autoGenerate = true) val id: Long = 0, val name: String)

@Entity data class Subject(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val spaceId: Long, val name: String, val color: Long
)

@Entity data class Topic(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val subjectId: Long, val parentId: Long?, val name: String, val done: Boolean = false
)

@Entity data class Session(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val subjectId: Long, val startMs: Long, val seconds: Int
)

/** date is ISO yyyy-MM-dd, times are minutes since midnight. */
@Entity data class TimeSlot(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String, val date: String, val startMin: Int, val endMin: Int
)

/** kind: Workout | Food | Expense | Hobby */
@Entity data class Entry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: String, val title: String, val amount: Double, val note: String, val ts: Long
)

@Dao interface AppDao {
    @Query("SELECT * FROM Space ORDER BY id") fun spaces(): Flow<List<Space>>
    @Insert suspend fun insertSpace(s: Space): Long

    @Query("SELECT * FROM Subject ORDER BY id") fun allSubjects(): Flow<List<Subject>>
    @Insert suspend fun insertSubject(s: Subject): Long
    @Query("DELETE FROM Subject WHERE id = :id") suspend fun deleteSubject(id: Long)
    @Query("DELETE FROM Topic WHERE subjectId = :id") suspend fun deleteTopicsOf(id: Long)
    @Query("DELETE FROM Session WHERE subjectId = :id") suspend fun deleteSessionsOf(id: Long)

    @Query("SELECT * FROM Topic ORDER BY id") fun allTopics(): Flow<List<Topic>>
    @Insert suspend fun insertTopic(t: Topic)
    @Update suspend fun updateTopic(t: Topic)
    @Query("DELETE FROM Topic WHERE id = :id OR parentId = :id") suspend fun deleteTopic(id: Long)

    @Query("SELECT * FROM Session") fun allSessions(): Flow<List<Session>>
    @Insert suspend fun insertSession(s: Session)

    @Query("SELECT * FROM TimeSlot WHERE date = :d ORDER BY startMin") fun slots(d: String): Flow<List<TimeSlot>>
    @Insert suspend fun insertSlot(s: TimeSlot)
    @Query("DELETE FROM TimeSlot WHERE id = :id") suspend fun deleteSlot(id: Long)

    @Query("SELECT * FROM Entry ORDER BY ts DESC") fun allEntries(): Flow<List<Entry>>
    @Insert suspend fun insertEntry(e: Entry)
    @Query("DELETE FROM Entry WHERE id = :id") suspend fun deleteEntry(id: Long)
}

@Database(
    entities = [Space::class, Subject::class, Topic::class, Session::class, TimeSlot::class, Entry::class],
    version = 1, exportSchema = false
)
abstract class AppDb : RoomDatabase() {
    abstract fun dao(): AppDao

    companion object {
        @Volatile private var inst: AppDb? = null
        fun get(c: Context): AppDb = inst ?: synchronized(this) {
            inst ?: Room.databaseBuilder(c.applicationContext, AppDb::class.java, "trackit.db")
                .build().also { inst = it }
        }
    }
}
