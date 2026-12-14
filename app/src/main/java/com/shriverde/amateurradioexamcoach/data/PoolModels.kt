package com.shriverde.amateurradioexamcoach.data

enum class LicenseElement(
    val id: String,
    val label: String,
    val assetName: String,
    val examLength: Int,
    val passingScore: Int,
    val examMinutes: Int,
) {
    TECHNICIAN("TECHNICIAN", "Technician", "technician.json", 35, 26, 35),
    GENERAL("GENERAL", "General", "general.json", 35, 26, 35),
    EXTRA("EXTRA", "Amateur Extra", "extra.json", 50, 37, 50);

    companion object {
        fun fromId(id: String): LicenseElement? = entries.firstOrNull { it.id == id }
    }
}

data class AnswerChoice(val label: String, val text: String)

data class ExamQuestion(
    val id: String,
    val element: LicenseElement,
    val poolVersion: String,
    val effectiveFrom: String,
    val effectiveTo: String,
    val subelement: String,
    val topicId: String,
    val topic: String,
    val questionText: String,
    val choices: List<AnswerChoice>,
    val correctAnswer: String,
    val explanation: String?,
    val diagramAssetReference: String?,
    val sourceUrl: String,
    val withdrawn: Boolean,
) {
    val groupCode: String get() = id.take(3)
    val diagramAssetPath: String? get() = diagramAssetReference?.let { "diagrams/$it.png" }
}

data class WithdrawnQuestion(
    val id: String,
    val withdrawn: Boolean,
    val noticeDate: String?,
    val sourceUrl: String,
)

data class QuestionPool(
    val element: LicenseElement,
    val version: String,
    val effectiveFrom: String,
    val effectiveTo: String,
    val errataAsOf: String,
    val sourceUrl: String,
    val pdfUrl: String,
    val questions: List<ExamQuestion>,
    val withdrawnQuestions: List<WithdrawnQuestion>,
) {
    val activeQuestions: List<ExamQuestion> = questions.filterNot { question ->
        question.withdrawn || withdrawnQuestions.any { it.withdrawn && it.id == question.id }
    }
}
