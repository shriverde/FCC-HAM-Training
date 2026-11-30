package com.shriverde.amateurradioexamcoach.data

import android.content.res.AssetManager
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException

class QuestionPoolRepository(private val assets: AssetManager) {
    fun loadPools(): Map<LicenseElement, QuestionPool> = LicenseElement.entries.associateWith { element ->
        try {
            assets.open("pools/${element.assetName}").bufferedReader().use { reader ->
                parsePool(JSONObject(reader.readText()), element)
            }
        } catch (exception: IOException) {
            throw IllegalStateException(
                "The ${element.label} question pool is missing. Reinstall the app or replace " +
                    "assets/pools/${element.assetName} with a validated NCVEC pool file.",
                exception,
            )
        } catch (exception: JSONException) {
            throw IllegalStateException(
                "The ${element.label} question pool is invalid. Check its JSON format and try again.",
                exception,
            )
        } catch (exception: IllegalArgumentException) {
            throw IllegalStateException(
                "The ${element.label} question pool failed validation: ${exception.message}",
                exception,
            )
        }
    }

    private fun parsePool(json: JSONObject, expectedElement: LicenseElement): QuestionPool {
        require(json.getInt("schemaVersion") == 1) { "Unsupported question pool schema." }
        require(json.getString("element") == expectedElement.id) { "Pool element does not match its file." }

        val version = json.getString("poolVersion")
        val effectiveFrom = json.getString("effectiveFrom")
        val effectiveTo = json.getString("effectiveTo")
        val sourceUrl = json.getString("sourceUrl")
        val questionsJson = json.getJSONArray("questions")
        val questions = buildList {
            for (index in 0 until questionsJson.length()) {
                val item = questionsJson.getJSONObject(index)
                val itemElement = LicenseElement.fromId(item.getString("element"))
                    ?: error("Unknown license element in ${item.getString("id")}.")
                val choicesJson = item.getJSONArray("choices")
                val choices = buildList {
                    for (choiceIndex in 0 until choicesJson.length()) {
                        val choice = choicesJson.getJSONObject(choiceIndex)
                        add(AnswerChoice(choice.getString("label"), choice.getString("text")))
                    }
                }
                val question = ExamQuestion(
                    id = item.getString("id"),
                    element = itemElement,
                    poolVersion = item.getString("poolVersion"),
                    effectiveFrom = item.getString("effectiveFrom"),
                    effectiveTo = item.getString("effectiveTo"),
                    subelement = item.getString("subelement"),
                    topicId = item.getString("topicId"),
                    topic = item.getString("topic"),
                    questionText = item.getString("questionText"),
                    choices = choices,
                    correctAnswer = item.getString("correctAnswer"),
                    explanation = item.opt("explanation")
                        ?.takeUnless { it == JSONObject.NULL }
                        ?.toString()
                        ?.takeIf { it.isNotBlank() },
                    diagramAssetReference = item.opt("diagramAssetReference")
                        ?.takeUnless { it == JSONObject.NULL }
                        ?.toString()
                        ?.takeIf { it.isNotBlank() },
                    sourceUrl = item.getString("sourceUrl"),
                    withdrawn = item.getBoolean("withdrawn"),
                )
                require(question.element == expectedElement) { "Question ${question.id} is in the wrong pool." }
                require(question.poolVersion == version) { "Question ${question.id} has a different pool version." }
                require(question.effectiveFrom == effectiveFrom && question.effectiveTo == effectiveTo) {
                    "Question ${question.id} has different effective dates."
                }
                require(question.id.matches(QUESTION_ID) && question.id.startsWith(elementPrefix(expectedElement))) {
                    "Question ${question.id} has an invalid ID."
                }
                require(
                    question.subelement == question.id.take(2) &&
                        question.topicId == question.id.take(3),
                ) {
                    "Question ${question.id} has an invalid syllabus classification."
                }
                require(question.questionText.isNotBlank() && question.topicId.isNotBlank() && question.topic.isNotBlank()) {
                    "Question ${question.id} is missing question or topic text."
                }
                require(question.choices.map { it.label } == listOf("A", "B", "C", "D")) {
                    "Question ${question.id} must have four choices in A-D order."
                }
                require(question.correctAnswer in question.choices.map { it.label }) {
                    "Question ${question.id} has an invalid correct answer."
                }
                require(question.choices.all { it.text.isNotBlank() } && question.sourceUrl.isNotBlank()) {
                    "Question ${question.id} is missing an answer or source."
                }
                require(!question.withdrawn) { "Withdrawn questions must not be included for practice." }
                add(question)
            }
        }
        require(questions.isNotEmpty()) { "The pool contains no practice questions." }
        require(questions.map { it.id }.distinct().size == questions.size) { "The pool has duplicate question IDs." }

        val withdrawnJson = json.getJSONArray("withdrawnQuestions")
        val withdrawn = buildList {
            for (index in 0 until withdrawnJson.length()) {
                val item = withdrawnJson.getJSONObject(index)
                add(
                    WithdrawnQuestion(
                        id = item.getString("id"),
                        withdrawn = item.getBoolean("withdrawn"),
                        noticeDate = item.opt("noticeDate")
                            ?.takeUnless { it == JSONObject.NULL }
                            ?.toString(),
                        sourceUrl = item.getString("sourceUrl"),
                    ),
                )
            }
        }
        require(withdrawn.all { it.withdrawn }) { "Withdrawal notices must be marked withdrawn." }
        require(withdrawn.all { it.id.matches(QUESTION_ID) && it.sourceUrl.isNotBlank() }) {
            "A withdrawal notice has an invalid question ID or source."
        }
        require(withdrawn.map { it.id }.distinct().size == withdrawn.size) {
            "The pool has duplicate withdrawal notices."
        }
        require(withdrawn.none { notice -> questions.any { it.id == notice.id } }) {
            "Withdrawn question IDs must not also appear in practice questions."
        }

        return QuestionPool(
            element = expectedElement,
            version = version,
            effectiveFrom = effectiveFrom,
            effectiveTo = effectiveTo,
            errataAsOf = json.getString("errataAsOf"),
            sourceUrl = sourceUrl,
            pdfUrl = json.getString("pdfUrl"),
            questions = questions,
            withdrawnQuestions = withdrawn,
        )
    }

    private fun elementPrefix(element: LicenseElement): String = when (element) {
        LicenseElement.TECHNICIAN -> "T"
        LicenseElement.GENERAL -> "G"
        LicenseElement.EXTRA -> "E"
    }

    private companion object {
        val QUESTION_ID = Regex("^[TGE]\\d[A-Z]\\d{2}$")
    }
}
