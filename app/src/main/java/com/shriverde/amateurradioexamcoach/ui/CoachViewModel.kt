package com.shriverde.amateurradioexamcoach.ui

import android.app.Application
import android.database.sqlite.SQLiteException
import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.shriverde.amateurradioexamcoach.CoachApplication
import com.shriverde.amateurradioexamcoach.data.AnswerChoice
import com.shriverde.amateurradioexamcoach.data.ExamQuestion
import com.shriverde.amateurradioexamcoach.data.LicenseElement
import com.shriverde.amateurradioexamcoach.data.MockExamGenerator
import com.shriverde.amateurradioexamcoach.data.PracticeSessionEntity
import com.shriverde.amateurradioexamcoach.data.ProgressExport
import com.shriverde.amateurradioexamcoach.data.QuestionAttemptEntity
import com.shriverde.amateurradioexamcoach.data.QuestionPool
import com.shriverde.amateurradioexamcoach.data.Sm2Scheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONException
import java.io.IOException
import java.util.UUID

enum class PracticeMode(val label: String) {
    TOPIC("Study by topic"),
    RANDOM("Random practice"),
    MISSED("Missed questions"),
    SMART("Daily Smart Queue"),
    EXAM("Timed mock exam"),
}

data class PoolScreenState(
    val pools: Map<LicenseElement, QuestionPool> = emptyMap(),
    val isLoading: Boolean = true,
    val error: String? = null,
)

data class PracticeState(
    val sessionId: String,
    val mode: PracticeMode,
    val element: LicenseElement,
    val questions: List<ExamQuestion>,
    val startedAt: Long,
    val choiceOrder: Map<String, List<AnswerChoice>> = emptyMap(),
    val flaggedQuestionIds: Set<String> = emptySet(),
    val selectedAnswers: Map<String, String> = emptyMap(),
    val submittedQuestionIds: Set<String> = emptySet(),
    val currentIndex: Int = 0,
    val answeredCount: Int = 0,
    val correctCount: Int = 0,
    val examSubmitted: Boolean = false,
    val examScore: Int? = null,
    val remainingSeconds: Int? = null,
    val finished: Boolean = false,
) {
    val currentQuestion: ExamQuestion
        get() = questions[currentIndex]

    val currentChoices: List<AnswerChoice>
        get() = choiceOrder[currentQuestion.id] ?: currentQuestion.choices

    val isCurrentQuestionSubmitted: Boolean
        get() = currentQuestion.id in submittedQuestionIds
}

data class AreaAccuracy(
    val label: String,
    val element: LicenseElement,
    val attempted: Int,
    val correct: Int,
    val uniqueQuestions: Int,
) {
    val accuracy: Float
        get() = if (attempted == 0) 0f else correct.toFloat() / attempted
}

data class SubelementReadiness(
    val element: LicenseElement,
    val subelementCode: String,
    val seen: Int,
    val available: Int,
    val accuracy: Float,
    val weakGroups: List<String>,
) {
    val coverage: Float get() = seen.toFloat() / available
    val readiness: Float get() = 0.4f * coverage + 0.6f * accuracy
}

data class DashboardSummary(
    val attemptedQuestions: Int = 0,
    val uniqueQuestions: Int = 0,
    val availableQuestions: Int = 0,
    val correctAttempts: Int = 0,
    val elementAccuracy: List<AreaAccuracy> = emptyList(),
    val subelementReadiness: List<SubelementReadiness> = emptyList(),
    val recentSessions: List<PracticeSessionEntity> = emptyList(),
    val missedQuestionIds: Set<String> = emptySet(),
    val markedQuestionIds: Set<String> = emptySet(),
) {
    val accuracy: Float
        get() = if (attemptedQuestions == 0) 0f else correctAttempts.toFloat() / attemptedQuestions
}

class CoachViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as CoachApplication).container
    private val _poolState = MutableStateFlow(PoolScreenState())
    val poolState = _poolState.asStateFlow()

    private val _dashboard = MutableStateFlow(DashboardSummary())
    val dashboard = _dashboard.asStateFlow()

    private val _practice = MutableStateFlow<PracticeState?>(null)
    val practice = _practice.asStateFlow()

    private val _notice = MutableStateFlow<String?>(null)
    val notice = _notice.asStateFlow()

    private val preferences = application.getSharedPreferences("study_settings", Application.MODE_PRIVATE)
    private val _shuffleChoices = MutableStateFlow(preferences.getBoolean("shuffle_choices", false))
    val shuffleChoices = _shuffleChoices.asStateFlow()

    private val progressWrites = Mutex()
    private var examTimer: Job? = null
    private var currentProgress = ProgressExport(emptyList(), emptyList(), emptyList())

    init {
        viewModelScope.launch {
            try {
                val loaded = withContext(Dispatchers.IO) { container.poolRepository.loadPools() }
                _poolState.value = PoolScreenState(pools = loaded, isLoading = false)
                refreshDashboard(currentProgress)
                synchronizeCards()
            } catch (exception: IllegalStateException) {
                _poolState.value = PoolScreenState(
                    isLoading = false,
                    error = exception.message ?: "The question pools could not be loaded.",
                )
            }
        }
        viewModelScope.launch {
            try {
                container.progressRepository.progress.collect { progress ->
                    currentProgress = progress
                    refreshDashboard(progress)
                    synchronizeCards()
                }
            } catch (exception: SQLiteException) {
                _notice.value = "Local study progress could not be read: ${exception.message ?: "database error"}"
            } catch (exception: IllegalStateException) {
                _notice.value = "Local study progress could not be read: ${exception.message ?: "database error"}"
            }
        }
    }

    fun consumeNotice() {
        _notice.value = null
    }

    fun showMessage(message: String) {
        _notice.value = message
    }

    fun setShuffleChoices(enabled: Boolean) {
        _shuffleChoices.value = enabled
        preferences.edit().putBoolean("shuffle_choices", enabled).apply()
    }

    private suspend fun synchronizeCards() {
        val pools = _poolState.value.pools.values
        if (pools.isEmpty()) return
        try {
            container.srsRepository.synchronize(pools)
        } catch (exception: SQLiteException) {
            _notice.value = "Smart Queue progress could not be saved: ${exception.message ?: "database error"}"
        } catch (exception: IllegalStateException) {
            _notice.value = "Smart Queue progress could not be saved: ${exception.message ?: "database error"}"
        }
    }

    suspend fun startPractice(
        element: LicenseElement,
        mode: PracticeMode,
        topicIds: Set<String> = emptySet(),
        questionCount: Int = 10,
    ): Boolean {
        val pool = _poolState.value.pools[element]
        if (pool == null) {
            _notice.value = "The ${element.label} pool is not available."
            return false
        }
        val eligible = pool.activeQuestions.filter { question ->
            topicIds.isEmpty() || question.groupCode in topicIds
        }
        val questions = try {
            when (mode) {
                PracticeMode.TOPIC -> eligible.sortedBy { it.id }
                PracticeMode.RANDOM -> eligible.shuffled().take(questionCount.coerceAtLeast(1))
                PracticeMode.MISSED -> {
                    val missedIds = _dashboard.value.missedQuestionIds + _dashboard.value.markedQuestionIds
                    eligible.filter { it.id in missedIds }.shuffled()
                }
                PracticeMode.EXAM -> MockExamGenerator.generate(pool)
                PracticeMode.SMART -> {
                    val cards = progressWrites.withLock {
                        container.srsRepository.synchronize(_poolState.value.pools.values)
                    }
                    Sm2Scheduler.dailyQueue(eligible, cards, System.currentTimeMillis())
                        .take(questionCount.coerceAtLeast(1))
                }
            }
        } catch (exception: IllegalArgumentException) {
            _notice.value = exception.message
            return false
        } catch (exception: IllegalStateException) {
            _notice.value = "Smart Queue progress could not be read: ${exception.message ?: "database error"}"
            return false
        } catch (exception: SQLiteException) {
            _notice.value = "Smart Queue progress could not be read: ${exception.message ?: "database error"}"
            return false
        }
        if (questions.isEmpty()) {
            _notice.value = if (mode == PracticeMode.SMART) {
                "No reviews are due and no unseen questions remain for this selection."
            } else {
                "No eligible questions are available for this selection."
            }
            return false
        }

        val now = System.currentTimeMillis()
        val isExam = mode == PracticeMode.EXAM
        val state = PracticeState(
            sessionId = UUID.randomUUID().toString(),
            mode = mode,
            element = element,
            questions = questions,
            startedAt = now,
            choiceOrder = if (!isExam && shuffleChoices.value) {
                questions.associate { it.id to it.choices.shuffled() }
            } else {
                emptyMap()
            },
            remainingSeconds = if (isExam) element.examMinutes * 60 else null,
        )
        _practice.value = state
        examTimer?.cancel()
        if (isExam) startExamTimer(state)
        viewModelScope.launch {
            persistProgress("Practice session could not be saved") {
                container.progressRepository.saveSession(
                    state.toSession(finishedAt = null).copy(totalQuestions = if (isExam) questions.size else 0),
                )
            }
        }
        return true
    }

    fun selectAnswer(answer: String) {
        val state = _practice.value ?: return
        if (state.examSubmitted || (state.mode != PracticeMode.EXAM && state.isCurrentQuestionSubmitted)) return
        val question = state.currentQuestion
        if (answer !in question.choices.map { it.label }) return
        _practice.value = state.copy(selectedAnswers = state.selectedAnswers + (question.id to answer))
    }

    fun submitStudyAnswer() {
        val state = _practice.value ?: return
        if (state.mode == PracticeMode.EXAM || state.examSubmitted || state.isCurrentQuestionSubmitted) return
        val question = state.currentQuestion
        val selected = state.selectedAnswers[question.id] ?: return
        val attempt = createAttempt(question, selected)
        val updated = state.copy(
            submittedQuestionIds = state.submittedQuestionIds + question.id,
            answeredCount = state.answeredCount + 1,
            correctCount = state.correctCount + if (attempt.isCorrect) 1 else 0,
        )
        _practice.value = updated
        viewModelScope.launch {
            persistProgress("This answer could not be saved to local progress") {
                container.progressRepository.recordResults(
                    listOf(attempt), updated.toSession(finishedAt = null),
                )
            }
        }
    }

    fun retryCurrentQuestion() {
        val state = _practice.value ?: return
        if (state.mode == PracticeMode.EXAM || state.examSubmitted) return
        val id = state.currentQuestion.id
        _practice.value = state.copy(
            selectedAnswers = state.selectedAnswers - id,
            submittedQuestionIds = state.submittedQuestionIds - id,
        )
    }

    fun nextQuestion() {
        val state = _practice.value ?: return
        if (state.mode == PracticeMode.EXAM || !state.isCurrentQuestionSubmitted) return
        if (state.currentIndex == state.questions.lastIndex) {
            finishPractice()
        } else {
            _practice.value = state.copy(currentIndex = state.currentIndex + 1)
        }
    }

    fun goToExamQuestion(index: Int) {
        val state = _practice.value ?: return
        if (state.mode != PracticeMode.EXAM || state.examSubmitted || index !in state.questions.indices) return
        _practice.value = state.copy(currentIndex = index)
    }

    fun abandonExam() {
        val state = _practice.value ?: return
        if (state.mode != PracticeMode.EXAM || state.examSubmitted) return
        examTimer?.cancel()
        _practice.value = null
    }

    fun toggleExamFlag() {
        val state = _practice.value ?: return
        if (state.mode != PracticeMode.EXAM || state.examSubmitted) return
        val id = state.currentQuestion.id
        val flags = state.flaggedQuestionIds
        _practice.value = state.copy(flaggedQuestionIds = if (id in flags) flags - id else flags + id)
    }

    private fun startExamTimer(exam: PracticeState) {
        val deadline = SystemClock.elapsedRealtime() + exam.element.examMinutes * 60_000L
        examTimer = viewModelScope.launch {
            while (true) {
                val state = _practice.value ?: break
                if (state.sessionId != exam.sessionId || state.examSubmitted) break
                val remainingMs = deadline - SystemClock.elapsedRealtime()
                if (remainingMs <= 0L) {
                    submitExam()
                    break
                }
                _practice.value = state.copy(remainingSeconds = ((remainingMs + 999) / 1_000).toInt())
                delay((remainingMs - 1) % 1_000 + 1)
            }
        }
    }

    fun submitExam() {
        val state = _practice.value ?: return
        if (state.mode != PracticeMode.EXAM || state.examSubmitted) return
        val score = state.questions.count { question ->
            state.selectedAnswers[question.id] == question.correctAnswer
        }
        val attempts = state.questions.map { question ->
            createAttempt(question, state.selectedAnswers[question.id].orEmpty())
        }
        val finished = state.copy(
            examSubmitted = true,
            examScore = score,
            remainingSeconds = 0,
            answeredCount = state.selectedAnswers.size,
            correctCount = score,
        )
        _practice.value = finished
        viewModelScope.launch {
            persistProgress("Exam results could not be saved to local progress") {
                container.progressRepository.recordResults(
                    attempts,
                    finished.toSession(finishedAt = attempts.first().attemptedAt)
                        .copy(totalQuestions = finished.questions.size),
                )
            }
        }
    }

    fun markCurrentForReview() {
        val state = _practice.value ?: return
        val question = state.currentQuestion
        val alreadyMarked = question.id in _dashboard.value.markedQuestionIds
        viewModelScope.launch {
            persistProgress("The review mark could not be saved") {
                if (alreadyMarked) {
                    container.progressRepository.unmarkForReview(question.id)
                } else {
                    container.progressRepository.markForReview(
                        question.id,
                        question.element.id,
                        System.currentTimeMillis(),
                    )
                }
            }
        }
    }

    fun finishPractice() {
        val state = _practice.value ?: return
        if (state.mode == PracticeMode.EXAM || state.finished) return
        val finished = state.copy(finished = true)
        _practice.value = finished
        viewModelScope.launch {
            persistProgress("Practice result could not be saved") {
                container.progressRepository.saveSession(
                    finished.toSession(finishedAt = System.currentTimeMillis()),
                )
            }
        }
    }

    private suspend fun persistProgress(label: String, action: suspend () -> Unit) {
        try {
            progressWrites.withLock { action() }
        } catch (exception: SQLiteException) {
            _notice.value = "$label: ${exception.message ?: "database error"}"
        } catch (exception: IllegalStateException) {
            _notice.value = "$label: ${exception.message ?: "database error"}"
        }
    }

    fun clearProgress() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                progressWrites.withLock { container.progressRepository.clearProgress() }
                _notice.value = "Local study progress cleared."
            } catch (exception: IllegalStateException) {
                _notice.value = "Progress could not be cleared: ${exception.message ?: "database error"}"
            } catch (exception: SQLiteException) {
                _notice.value = "Progress could not be cleared: ${exception.message ?: "database error"}"
            }
        }
    }

    fun exportProgress(uri: Uri, asCsv: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val data = container.progressRepository.exportAll()
                val content = if (asCsv) container.progressRepository.toCsv(data) else container.progressRepository.toJson(data)
                getApplication<Application>().contentResolver.openOutputStream(uri)?.use { stream ->
                    stream.write(content.toByteArray(Charsets.UTF_8))
                } ?: throw IOException("The selected document could not be opened for writing.")
                _notice.value = "Progress exported successfully."
            } catch (exception: IOException) {
                _notice.value = "Progress export failed: ${exception.message ?: "file access error"}"
            } catch (exception: SecurityException) {
                _notice.value = "Progress export was not authorized by the selected document provider."
            } catch (exception: SQLiteException) {
                _notice.value = "Progress export failed: local study data could not be read."
            } catch (exception: IllegalStateException) {
                _notice.value = "Progress export failed: local study data could not be read."
            }
        }
    }

    fun importProgress(uri: Uri, isCsv: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val content = getApplication<Application>().contentResolver.openInputStream(uri)
                    ?.bufferedReader(Charsets.UTF_8)
                    ?.use { it.readText() }
                    ?: throw IOException("The selected document could not be opened.")
                val repository = container.progressRepository
                val imported = if (isCsv) repository.fromCsv(content) else repository.fromJson(content)
                progressWrites.withLock { repository.importProgress(imported) }
                _notice.value = "Progress imported successfully."
            } catch (exception: IOException) {
                _notice.value = "Progress import failed: ${exception.message ?: "file access error"}"
            } catch (exception: JSONException) {
                _notice.value = "Progress import failed: the JSON file is invalid."
            } catch (exception: IllegalArgumentException) {
                _notice.value = "Progress import failed: ${exception.message ?: "the file format is invalid"}"
            } catch (exception: SecurityException) {
                _notice.value = "Progress import was not authorized by the selected document provider."
            } catch (exception: SQLiteException) {
                _notice.value = "Progress import failed: local study data could not be saved."
            } catch (exception: IllegalStateException) {
                _notice.value = "Progress import failed: local study data could not be saved."
            }
        }
    }

    private fun createAttempt(question: ExamQuestion, answer: String) = QuestionAttemptEntity(
        questionId = question.id,
        element = question.element.id,
        subelement = question.subelement,
        selectedAnswer = answer,
        isCorrect = answer == question.correctAnswer,
        attemptedAt = System.currentTimeMillis(),
    )

    private fun refreshDashboard(progress: ProgressExport) {
        val attempts = progress.attempts
        val pools = _poolState.value.pools
        val elementStats = LicenseElement.entries.map { element ->
            val relevant = attempts.filter { it.element == element.id }
            AreaAccuracy(
                label = element.label,
                element = element,
                attempted = relevant.size,
                correct = relevant.count { it.isCorrect },
                uniqueQuestions = relevant.map { it.questionId }.distinct().size,
            )
        }
        val activeQuestions = pools.values.flatMap { it.activeQuestions }
        val answeredById = attempts.filter { it.selectedAnswer.isNotEmpty() }.groupBy { it.questionId }
        val subelementStats = activeQuestions.groupBy { it.subelement }.map { (code, questions) ->
            val element = questions.first().element
            val passingAccuracy = element.passingScore.toFloat() / element.examLength
            val answers = questions.flatMap { answeredById[it.id].orEmpty() }
            val weakGroups = questions.groupBy { it.groupCode }.mapNotNull { (group, members) ->
                val groupAnswers = members.flatMap { answeredById[it.id].orEmpty() }
                if (groupAnswers.isEmpty()) return@mapNotNull null
                val accuracy = groupAnswers.count { it.isCorrect }.toFloat() / groupAnswers.size
                if (accuracy < passingAccuracy) group to accuracy else null
            }.sortedBy { it.second }.map { it.first }
            SubelementReadiness(
                element = element,
                subelementCode = code,
                seen = questions.count { it.id in answeredById },
                available = questions.size,
                accuracy = if (answers.isEmpty()) 0f else answers.count { it.isCorrect }.toFloat() / answers.size,
                weakGroups = weakGroups,
            )
        }.sortedBy { it.readiness }
        _dashboard.value = DashboardSummary(
            attemptedQuestions = attempts.size,
            uniqueQuestions = attempts.map { it.questionId }.distinct().size,
            availableQuestions = activeQuestions.size,
            correctAttempts = attempts.count { it.isCorrect },
            elementAccuracy = elementStats,
            subelementReadiness = subelementStats,
            recentSessions = progress.sessions,
            missedQuestionIds = attempts.filterNot { it.isCorrect }.map { it.questionId }.toSet(),
            markedQuestionIds = progress.reviewMarkers.map { it.questionId }.toSet(),
        )
    }

    private fun PracticeState.toSession(finishedAt: Long?) = PracticeSessionEntity(
        sessionId = sessionId,
        mode = mode.name,
        element = element.id,
        startedAt = startedAt,
        finishedAt = finishedAt,
        score = correctCount,
        totalQuestions = answeredCount,
    )
}
