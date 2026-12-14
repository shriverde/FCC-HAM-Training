package com.shriverde.amateurradioexamcoach.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "question_attempts")
data class QuestionAttemptEntity(
    @PrimaryKey(autoGenerate = true) val attemptId: Long = 0,
    val questionId: String,
    val element: String,
    val subelement: String,
    val selectedAnswer: String,
    val isCorrect: Boolean,
    val attemptedAt: Long,
)

@Entity(tableName = "review_markers")
data class ReviewMarkerEntity(
    @PrimaryKey val questionId: String,
    val element: String,
    val markedAt: Long,
)

@Entity(tableName = "practice_sessions")
data class PracticeSessionEntity(
    @PrimaryKey val sessionId: String,
    val mode: String,
    val element: String,
    val startedAt: Long,
    val finishedAt: Long?,
    val score: Int,
    val totalQuestions: Int,
)

@Dao
interface ProgressDao {
    @Query("SELECT * FROM question_attempts ORDER BY attemptedAt DESC")
    fun observeAttempts(): Flow<List<QuestionAttemptEntity>>

    @Query("SELECT * FROM review_markers ORDER BY markedAt DESC")
    fun observeReviewMarkers(): Flow<List<ReviewMarkerEntity>>

    @Query("SELECT * FROM practice_sessions ORDER BY startedAt DESC LIMIT 10")
    fun observeRecentSessions(): Flow<List<PracticeSessionEntity>>

    @Query("SELECT * FROM question_attempts ORDER BY attemptedAt DESC, attemptId DESC")
    suspend fun getAllAttempts(): List<QuestionAttemptEntity>

    @Query("SELECT * FROM review_markers ORDER BY markedAt DESC")
    suspend fun getAllReviewMarkers(): List<ReviewMarkerEntity>

    @Query("SELECT * FROM practice_sessions ORDER BY startedAt DESC")
    suspend fun getAllSessions(): List<PracticeSessionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveReviewMarker(marker: ReviewMarkerEntity)

    @Query("DELETE FROM review_markers WHERE questionId = :questionId")
    suspend fun removeReviewMarker(questionId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveSession(session: PracticeSessionEntity)

    @Query("DELETE FROM question_attempts")
    suspend fun clearAttempts()

    @Query("DELETE FROM review_markers")
    suspend fun clearReviewMarkers()

    @Query("DELETE FROM practice_sessions")
    suspend fun clearSessions()

    @Insert
    suspend fun importAttempts(items: List<QuestionAttemptEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun importReviewMarkers(items: List<ReviewMarkerEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun importSessions(items: List<PracticeSessionEntity>)

    @Transaction
    suspend fun recordResults(attempts: List<QuestionAttemptEntity>, session: PracticeSessionEntity) {
        importAttempts(attempts)
        saveSession(session)
    }

    @Transaction
    suspend fun replaceProgress(
        attempts: List<QuestionAttemptEntity>,
        markers: List<ReviewMarkerEntity>,
        sessions: List<PracticeSessionEntity>,
    ) {
        clearAttempts()
        clearReviewMarkers()
        clearSessions()
        if (attempts.isNotEmpty()) importAttempts(attempts)
        if (markers.isNotEmpty()) importReviewMarkers(markers)
        if (sessions.isNotEmpty()) importSessions(sessions)
    }

    @Transaction
    suspend fun clearProgress() {
        clearAttempts()
        clearReviewMarkers()
        clearSessions()
    }
}

@Database(
    entities = [QuestionAttemptEntity::class, ReviewMarkerEntity::class, PracticeSessionEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class CoachDatabase : RoomDatabase() {
    abstract fun progressDao(): ProgressDao

    companion object {
        const val DATABASE_NAME = "amateur_radio_exam_coach.db"
    }
}
