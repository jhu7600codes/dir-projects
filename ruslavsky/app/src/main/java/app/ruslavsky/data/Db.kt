package app.ruslavsky.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import app.ruslavsky.srs.SrsState
import kotlinx.coroutines.flow.Flow

/** one flashcard, its id is the word */
@Entity(tableName = "cards")
data class CardEntity(
    @PrimaryKey val id: String,
    val ease: Double = 2.5,
    val intervalDays: Int = 0,
    val reps: Int = 0,
    val lapses: Int = 0,
    val dueAt: Long,
    val introducedAt: Long,
) {
    val srs: SrsState get() = SrsState(ease, intervalDays, reps, lapses)
}

/** xp earned per day; a day with a row counts toward the streak */
@Entity(tableName = "days")
data class DayEntity(@PrimaryKey val epochDay: Long, val xp: Int)

/** a finished course lesson (lesson, challenge or gold), by its id in course.json */
@Entity(tableName = "course")
data class CourseEntity(@PrimaryKey val id: String, val completedAt: Long, val mistakes: Int)

@Dao
interface CardDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(cards: List<CardEntity>)

    @Update
    suspend fun update(card: CardEntity)

    @Query("SELECT * FROM cards WHERE dueAt <= :now ORDER BY dueAt LIMIT :limit")
    suspend fun due(now: Long, limit: Int): List<CardEntity>

    @Query("SELECT COUNT(*) FROM cards WHERE dueAt <= :now")
    fun dueCount(now: Long): Flow<Int>

    @Query("SELECT id FROM cards")
    suspend fun ids(): List<String>

    @Query("SELECT * FROM cards")
    fun all(): Flow<List<CardEntity>>
}

@Dao
interface ProgressDao {
    @Query("SELECT * FROM days ORDER BY epochDay")
    fun days(): Flow<List<DayEntity>>

    @Query("INSERT OR IGNORE INTO days (epochDay, xp) VALUES (:day, 0)")
    suspend fun ensureDay(day: Long)

    @Query("UPDATE days SET xp = xp + :xp WHERE epochDay = :day")
    suspend fun addToDay(day: Long, xp: Int)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun completeCourse(lesson: CourseEntity)

    @Query("SELECT * FROM course")
    fun course(): Flow<List<CourseEntity>>

    @Query("SELECT * FROM course")
    suspend fun courseNow(): List<CourseEntity>
}

@Database(entities = [CardEntity::class, DayEntity::class, CourseEntity::class], version = 1)
abstract class RuslavskyDb : RoomDatabase() {
    abstract fun cards(): CardDao
    abstract fun progress(): ProgressDao

    companion object {
        fun create(context: Context) =
            Room.databaseBuilder(context, RuslavskyDb::class.java, "ruslavsky.db").build()
    }
}
