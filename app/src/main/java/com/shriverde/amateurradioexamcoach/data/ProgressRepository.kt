package com.shriverde.amateurradioexamcoach.data

import kotlinx.coroutines.flow.combine
import org.json.JSONArray
import org.json.JSONObject

data class ProgressExport(
    val attempts: List<QuestionAttemptEntity>,
    val reviewMarkers: List<ReviewMarkerEntity>,
    val sessions: List<PracticeSessionEntity>,
)

class ProgressRepository(private val dao: ProgressDao) {
    val progress = combine(
        dao.observeAttempts(),
        dao.observeReviewMarkers(),
        dao.observeRecentSessions(),
    ) { attempts, markers, sessions ->
        ProgressExport(attempts, markers, sessions)
    }

    suspend fun attemptHistory() = dao.getAllAttempts()

    suspend fun recordResults(attempts: List<QuestionAttemptEntity>, session: PracticeSessionEntity) =
        dao.recordResults(attempts, session)

    suspend fun markForReview(questionId: String, element: String, markedAt: Long) =
        dao.saveReviewMarker(ReviewMarkerEntity(questionId, element, markedAt))

    suspend fun unmarkForReview(questionId: String) = dao.removeReviewMarker(questionId)

    suspend fun saveSession(session: PracticeSessionEntity) = dao.saveSession(session)

    suspend fun clearProgress() = dao.clearProgress()

    suspend fun exportAll() = ProgressExport(
        attempts = dao.getAllAttempts(),
        reviewMarkers = dao.getAllReviewMarkers(),
        // Schema v1 readers on the main branch recognize RANDOM for mixed practice sessions.
        sessions = dao.getAllSessions().map { if (it.mode == "SMART") it.copy(mode = "RANDOM") else it },
    )

    suspend fun importProgress(data: ProgressExport) {
        validate(data)
        dao.replaceProgress(data.attempts, data.reviewMarkers, data.sessions)
    }

    private fun validate(data: ProgressExport) {
        val validElements = setOf("TECHNICIAN", "GENERAL", "EXTRA")
        val validModes = setOf("TOPIC", "RANDOM", "MISSED", "EXAM")
        val questionId = Regex("^[TGE]\\d[A-Z]\\d{2}$")
        data.attempts.forEach { attempt ->
            require(questionId.matches(attempt.questionId)) { "Invalid question ID ${attempt.questionId}." }
            require(attempt.element in validElements && attempt.questionId.startsWith(elementPrefix(attempt.element))) {
                "The license element does not match ${attempt.questionId}."
            }
            require(attempt.subelement == attempt.questionId.take(2)) {
                "Invalid subelement for ${attempt.questionId}."
            }
            require(attempt.selectedAnswer.isEmpty() || attempt.selectedAnswer in listOf("A", "B", "C", "D")) {
                "Invalid answer choice for ${attempt.questionId}."
            }
            require(!attempt.isCorrect || attempt.selectedAnswer.isNotEmpty()) {
                "An unanswered question cannot be marked correct."
            }
            require(attempt.attemptedAt > 0) { "Invalid attempt date for ${attempt.questionId}." }
        }
        require(data.reviewMarkers.map { it.questionId }.distinct().size == data.reviewMarkers.size) {
            "The progress file contains duplicate review markers."
        }
        data.reviewMarkers.forEach { marker ->
            require(questionId.matches(marker.questionId)) { "Invalid review question ID ${marker.questionId}." }
            require(marker.element in validElements && marker.questionId.startsWith(elementPrefix(marker.element))) {
                "The license element does not match review question ${marker.questionId}."
            }
            require(marker.markedAt > 0) { "Invalid review date for ${marker.questionId}." }
        }
        require(data.sessions.map { it.sessionId }.distinct().size == data.sessions.size) {
            "The progress file contains duplicate session IDs."
        }
        data.sessions.forEach { session ->
            require(session.sessionId.isNotBlank()) { "A session is missing its ID." }
            require(session.element in validElements && session.mode in validModes) {
                "Invalid session type or license element."
            }
            require(session.startedAt > 0 && (session.finishedAt == null || session.finishedAt >= session.startedAt)) {
                "Invalid dates for session ${session.sessionId}."
            }
            require(session.totalQuestions >= 0 && session.score in 0..session.totalQuestions) {
                "Invalid score for session ${session.sessionId}."
            }
        }
    }

    private fun elementPrefix(element: String) = when (element) {
        "TECHNICIAN" -> "T"
        "GENERAL" -> "G"
        "EXTRA" -> "E"
        else -> ""
    }

    fun toJson(data: ProgressExport): String = JSONObject().apply {
        put("schemaVersion", 1)
        put("attempts", JSONArray().apply {
            data.attempts.forEach { attempt ->
                put(JSONObject().apply {
                    put("questionId", attempt.questionId)
                    put("element", attempt.element)
                    put("subelement", attempt.subelement)
                    put("selectedAnswer", attempt.selectedAnswer)
                    put("isCorrect", attempt.isCorrect)
                    put("attemptedAt", attempt.attemptedAt)
                })
            }
        })
        put("reviewMarkers", JSONArray().apply {
            data.reviewMarkers.forEach { marker ->
                put(JSONObject().apply {
                    put("questionId", marker.questionId)
                    put("element", marker.element)
                    put("markedAt", marker.markedAt)
                })
            }
        })
        put("sessions", JSONArray().apply {
            data.sessions.forEach { session ->
                put(JSONObject().apply {
                    put("sessionId", session.sessionId)
                    put("mode", session.mode)
                    put("element", session.element)
                    put("startedAt", session.startedAt)
                    put("finishedAt", session.finishedAt ?: JSONObject.NULL)
                    put("score", session.score)
                    put("totalQuestions", session.totalQuestions)
                })
            }
        })
    }.toString(2)

    fun fromJson(json: String): ProgressExport {
        val root = JSONObject(json)
        require(root.getInt("schemaVersion") == 1) { "Unsupported progress export version." }
        val attempts = root.getJSONArray("attempts").asList { item ->
            QuestionAttemptEntity(
                questionId = item.getString("questionId"),
                element = item.getString("element"),
                subelement = item.getString("subelement"),
                selectedAnswer = item.getString("selectedAnswer"),
                isCorrect = item.getBoolean("isCorrect"),
                attemptedAt = item.getLong("attemptedAt"),
            )
        }
        val markers = root.getJSONArray("reviewMarkers").asList { item ->
            ReviewMarkerEntity(
                questionId = item.getString("questionId"),
                element = item.getString("element"),
                markedAt = item.getLong("markedAt"),
            )
        }
        val sessions = root.getJSONArray("sessions").asList { item ->
            PracticeSessionEntity(
                sessionId = item.getString("sessionId"),
                mode = item.getString("mode"),
                element = item.getString("element"),
                startedAt = item.getLong("startedAt"),
                finishedAt = item.optLong("finishedAt").takeIf { it > 0 },
                score = item.getInt("score"),
                totalQuestions = item.getInt("totalQuestions"),
            )
        }
        return ProgressExport(attempts, markers, sessions)
    }

    fun toCsv(data: ProgressExport): String = buildString {
        appendLine("recordType,id,questionId,element,subelement,selectedAnswer,isCorrect,attemptedAt,mode,startedAt,finishedAt,score,totalQuestions")
        data.attempts.forEach { row ->
            appendCsvRow(
                listOf("attempt", "", row.questionId, row.element, row.subelement, row.selectedAnswer,
                    row.isCorrect.toString(), row.attemptedAt.toString(), "", "", "", "", ""),
            )
        }
        data.reviewMarkers.forEach { row ->
            appendCsvRow(
                listOf("review", "", row.questionId, row.element, "", "", "", row.markedAt.toString(),
                    "", "", "", "", ""),
            )
        }
        data.sessions.forEach { row ->
            appendCsvRow(
                listOf("session", row.sessionId, "", row.element, "", "", "",
                    row.finishedAt?.toString() ?: "", row.mode, row.startedAt.toString(),
                    row.finishedAt?.toString().orEmpty(), row.score.toString(), row.totalQuestions.toString()),
            )
        }
    }

    fun fromCsv(csv: String): ProgressExport {
        val records = parseCsv(csv)
        require(records.firstOrNull()?.firstOrNull() == "recordType") { "CSV header is missing or invalid." }
        val attempts = mutableListOf<QuestionAttemptEntity>()
        val markers = mutableMapOf<String, ReviewMarkerEntity>()
        val sessions = mutableListOf<PracticeSessionEntity>()
        records.drop(1).filter { row -> row.any(String::isNotBlank) }.forEach { row ->
            require(row.size == 13) { "Each CSV row must have 13 columns." }
            when (row[0]) {
                "attempt" -> attempts += QuestionAttemptEntity(
                    questionId = row[2],
                    element = row[3],
                    subelement = row[4],
                    selectedAnswer = row[5],
                    isCorrect = row[6].toBooleanStrict(),
                    attemptedAt = row[7].toLong(),
                )
                "review" -> markers[row[2]] = ReviewMarkerEntity(row[2], row[3], row[7].toLong())
                "session" -> sessions += PracticeSessionEntity(
                    sessionId = row[1],
                    mode = row[8],
                    element = row[3],
                    startedAt = row[9].toLong(),
                    finishedAt = row[10].takeIf(String::isNotBlank)?.toLong(),
                    score = row[11].toInt(),
                    totalQuestions = row[12].toInt(),
                )
                else -> throw IllegalArgumentException("Unknown CSV record type '${row[0]}'.")
            }
        }
        return ProgressExport(attempts, markers.values.toList(), sessions)
    }

    private fun <T> JSONArray.asList(transform: (JSONObject) -> T): List<T> =
        List(length()) { index -> transform(getJSONObject(index)) }

    private fun StringBuilder.appendCsvRow(values: List<String>) {
        appendLine(values.joinToString(",") { value ->
            "\"" + value.replace("\"", "\"\"") + "\""
        })
    }

    private fun parseCsv(csv: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val field = StringBuilder()
        var quoted = false
        var index = 0
        while (index < csv.length) {
            val char = csv[index]
            when {
                quoted && char == '"' && csv.getOrNull(index + 1) == '"' -> {
                    field.append('"')
                    index++
                }
                char == '"' -> quoted = !quoted
                char == ',' && !quoted -> {
                    row += field.toString()
                    field.clear()
                }
                (char == '\n' || char == '\r') && !quoted -> {
                    if (char == '\r' && csv.getOrNull(index + 1) == '\n') index++
                    row += field.toString()
                    rows += row
                    row = mutableListOf()
                    field.clear()
                }
                else -> field.append(char)
            }
            index++
        }
        require(!quoted) { "CSV contains an unterminated quoted field." }
        if (field.isNotEmpty() || row.isNotEmpty()) {
            row += field.toString()
            rows += row
        }
        return rows
    }
}
