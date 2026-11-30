package com.shriverde.amateurradioexamcoach.ui

import android.app.Application
import android.database.sqlite.SQLiteException
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.shriverde.amateurradioexamcoach.CoachApplication
import com.shriverde.amateurradioexamcoach.data.ExamQuestion
import com.shriverde.amateurradioexamcoach.data.LicenseElement
import com.shriverde.amateurradioexamcoach.data.PracticeSessionEntity
import com.shriverde.amateurradioexamcoach.data.ProgressExport
import com.shriverde.amateurradioexamcoach.data.QuestionAttemptEntity
import com.shriverde.amateurradioexamcoach.data.QuestionPool
import com.shriverde.amateurradioexamcoach.data.ReviewMarkerEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONException
import java.io.IOException
import java.util.UUID

enum class PracticeMode(val label: String) {
    TOPIC("Study by topic"),
    RANDOM("Random practice"),
    MISSED("Missed questions"),
    EXAM("Exam simulation"),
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

data class DashboardSummary(
    val attemptedQuestions: Int = 0,
    val uniqueQuestions: Int = 0,
    val availableQuestions: Int = 0,
    val correctAttempts: Int = 0,
    val elementAccuracy: List<AreaAccuracy> = emptyList(),
    val subelementAccuracy: List<AreaAccuracy> = emptyList(),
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

    private var currentProgress = ProgressExport(emptyList(), emptyList(), emptyList())

    init {
        viewModelScope.launch {
            try {
                val loaded = withContext(Dispatchers.IO) { container.poolRepository.loadPools() }
                _poolState.value = PoolScreenState(pools = loaded, isLoading = false)
                refreshDashboard(currentProgress)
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

    fun startPractice(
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
        val eligible = pool.questions.filter { question ->
            !question.withdrawn && (topicIds.isEmpty() || question.topicId in topicIds)
        }
        val candidates = if (mode == PracticeMode.MISSED) {
            val missedIds = _dashboard.value.missedQuestionIds + _dashboard.value.markedQuestionIds
            eligible.filter { it.id in missedIds }
        } else {
            eligible
        }
        val required = if (mode == PracticeMode.EXAM) element.examLength else 1
        if (candidates.size < required) {
            _notice.value = if (mode == PracticeMode.EXAM) {
                "The selected topics contain fewer than ${element.examLength} active questions. Clear topic filters to start an exam."
            } else {
                "No eligible questions are available for this selection."
            }
            return false
        }

        val ordered = when (mode) {
            PracticeMode.TOPIC -> candidates.sortedBy { it.id }
            PracticeMode.RANDOM, PracticeMode.MISSED, PracticeMode.EXAM -> candidates.shuffled()
        }
        val questions = if (mode == PracticeMode.TOPIC || mode == PracticeMode.MISSED) {
            ordered
        } else {
            ordered.take(if (mode == PracticeMode.EXAM) element.examLength else questionCount.coerceAtLeast(1))
        }
        val now = System.currentTimeMillis()
        val state = PracticeState(
            sessionId = UUID.randomUUID().toString(),
            mode = mode,
            element = element,
            questions = questions,
            startedAt = now,
            remainingSeconds = if (mode == PracticeMode.EXAM) element.examMinutes * 60 else null,
        )
        _practice.value = state
        viewModelScope.launch(Dispatchers.IO) {
            persistProgress("Practice session could not be saved") {
                container.progressRepository.saveSession(
                    PracticeSessionEntity(
                        sessionId = state.sessionId,
                        mode = mode.name,
                        element = element.id,
                        startedAt = now,
                        finishedAt = null,
                        score = 0,
                        totalQuestions = if (mode == PracticeMode.EXAM) element.examLength else 0,
                    ),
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
        viewModelScope.launch(Dispatchers.IO) {
            persistProgress("This answer could not be saved to local progress") {
                container.progressRepository.recordAttempt(attempt)
                container.progressRepository.saveSession(updated.toSession(finishedAt = null))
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

    fun nextExamQuestion() {
        val state = _practice.value ?: return
        if (state.mode != PracticeMode.EXAM || state.examSubmitted) return
        if (state.currentIndex < state.questions.lastIndex) {
            _practice.value = state.copy(currentIndex = state.currentIndex + 1)
        }
    }

    fun previousQuestion() {
        val state = _practice.value ?: return
        if (state.mode == PracticeMode.EXAM && !state.examSubmitted && state.currentIndex > 0) {
            _practice.value = state.copy(currentIndex = state.currentIndex - 1)
        }
    }

    fun tickExamTimer() {
        val state = _practice.value ?: return
        if (state.mode != PracticeMode.EXAM || state.examSubmitted || state.remainingSeconds == null) return
        if (state.remainingSeconds <= 1) {
            submitExam()
        } else {
            _practice.value = state.copy(remainingSeconds = state.remainingSeconds - 1)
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
            answeredCount = attempts.size,
            correctCount = score,
        )
        _practice.value = finished
        viewModelScope.launch(Dispatchers.IO) {
            persistProgress("Exam results could not be saved to local progress") {
                attempts.forEach { container.progressRepository.recordAttempt(it) }
                container.progressRepository.saveSession(finished.toSession(finishedAt = System.currentTimeMillis()))
            }
        }
    }

    fun markCurrentForReview() {
        val state = _practice.value ?: return
        val question = state.currentQuestion
        val alreadyMarked = question.id in _dashboard.value.markedQuestionIds
        viewModelScope.launch(Dispatchers.IO) {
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
        viewModelScope.launch(Dispatchers.IO) {
            persistProgress("Practice result could not be saved") {
                container.progressRepository.saveSession(
                    finished.toSession(finishedAt = System.currentTimeMillis()),
                )
            }
        }
    }

    private suspend fun persistProgress(label: String, action: suspend () -> Unit) {
        try {
            action()
        } catch (exception: SQLiteException) {
            _notice.value = "$label: ${exception.message ?: "database error"}"
        } catch (exception: IllegalStateException) {
            _notice.value = "$label: ${exception.message ?: "database error"}"
        }
    }

    fun clearProgress() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                container.progressRepository.clearProgress()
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
                repository.importProgress(imported)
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
        val attemptsBySubelement = attempts.groupBy { it.element to it.subelement }
        val subelementKeys = pools.values.flatMap { pool ->
            pool.questions.map { pool.element.id to it.subelement }
        }.distinct()
        val subelementStats = subelementKeys.mapNotNull { key ->
            val element = LicenseElement.fromId(key.first) ?: return@mapNotNull null
            val values = attemptsBySubelement[key].orEmpty()
            AreaAccuracy(
                label = "${element.label} ${key.second}",
                element = element,
                attempted = values.size,
                correct = values.count { it.isCorrect },
                uniqueQuestions = values.map { it.questionId }.distinct().size,
            )
        }.sortedBy { it.accuracy }
        val totalAvailable = pools.values.sumOf { it.questions.size }
        _dashboard.value = DashboardSummary(
            attemptedQuestions = attempts.size,
            uniqueQuestions = attempts.map { it.questionId }.distinct().size,
            availableQuestions = totalAvailable,
            correctAttempts = attempts.count { it.isCorrect },
            elementAccuracy = elementStats,
            subelementAccuracy = subelementStats,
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
