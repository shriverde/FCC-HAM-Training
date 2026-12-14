package com.shriverde.amateurradioexamcoach.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@Entity(tableName = "srs_cards")
data class SrsCardEntity(
    @PrimaryKey val questionId: String,
    val elementCode: String,
    val subelementCode: String,
    val groupCode: String,
    val repetitions: Int = 0,
    val intervalDays: Int = 0,
    val easeFactor: Double = 2.5,
    val nextReviewEpochMs: Long = 0,
    val totalAttempts: Int = 0,
    val correctAttempts: Int = 0,
)

@Dao
interface SrsDao {
    @Query("SELECT * FROM srs_cards")
    suspend fun getCards(): List<SrsCardEntity>

    @Upsert
    suspend fun upsertCards(cards: List<SrsCardEntity>)

    @Query("DELETE FROM srs_cards WHERE questionId = :questionId")
    suspend fun deleteCard(questionId: String)

    @Transaction
    suspend fun reconcile(cards: Collection<SrsCardEntity>) {
        val stored = getCards().associateBy { it.questionId }
        val currentIds = cards.map { it.questionId }.toSet()
        (stored.keys - currentIds).forEach { deleteCard(it) }
        val changed = cards.filter { stored[it.questionId] != it }
        if (changed.isNotEmpty()) upsertCards(changed)
    }
}

@Database(entities = [SrsCardEntity::class], version = 1, exportSchema = false)
abstract class SrsDatabase : RoomDatabase() {
    abstract fun srsDao(): SrsDao

    companion object {
        const val DATABASE_NAME = "ham_srs_progress.db"
    }
}

class SrsRepository(private val dao: SrsDao, private val progress: ProgressRepository) {
    private val syncMutex = Mutex()
    private var priorAttempts = emptyMap<String, List<QuestionAttemptEntity>>()
    private var priorCards = emptyMap<String, SrsCardEntity>()
    private var initialized = false

    // The append-only attempt history is authoritative between imports or clears.
    // Replaying it also repairs a missed update if the app stopped between database writes.
    suspend fun synchronize(pools: Collection<QuestionPool>): List<SrsCardEntity> =
        withContext(Dispatchers.Default) {
            syncMutex.withLock {
                val active = pools.flatMap { it.activeQuestions }.associateBy { it.id }
                val attempts = progress.attemptHistory()
                    .filter { it.selectedAnswer.isNotEmpty() && it.questionId in active }
                    .groupBy { it.questionId }

                if (initialized && attempts == priorAttempts) return@withLock priorCards.values.toList()
                val cards = attempts.mapValues { (id, history) ->
                    val previous = priorCards[id]
                    if (previous != null && history == priorAttempts[id]) {
                        previous
                    } else {
                        val question = active.getValue(id)
                        val seed = SrsCardEntity(id, question.element.id, question.subelement, question.groupCode)
                        history.sortedWith(compareBy({ it.attemptedAt }, { it.attemptId }))
                            .fold(seed) { card, attempt ->
                                Sm2Scheduler.review(card, attempt.isCorrect, attempt.attemptedAt)
                            }
                    }
                }
                dao.reconcile(cards.values)
                priorAttempts = attempts
                priorCards = cards
                initialized = true
                cards.values.toList()
            }
        }
}
