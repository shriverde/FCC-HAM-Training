package com.shriverde.amateurradioexamcoach.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.random.Random

class BundledPoolTest {
    private val assets = File("src/main/assets")
    private val pngSignature = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)

    private val pools by lazy {
        QuestionPoolRepository { path -> assets.resolve(path).readText() }.loadPools()
    }

    private fun load(element: LicenseElement): QuestionPool = pools.getValue(element)

    @Test
    fun everyBundledPoolHasValidAnswersAndPngFigures() {
        val filenames = assets.resolve("pools").listFiles().orEmpty().filter { it.extension == "json" }
        assertEquals(LicenseElement.entries.map { it.assetName }.toSet(), filenames.map { it.name }.toSet())

        LicenseElement.entries.forEach { element ->
            val pool = load(element)
            val questions = JSONObject(assets.resolve("pools/${element.assetName}").readText()).getJSONArray("questions")
            for (index in 0 until questions.length()) {
                val item = questions.getJSONObject(index)
                val id = item.getString("id")
                if (!item.getBoolean("withdrawn") && pool.withdrawnQuestions.none { it.id == id }) {
                    assertTrue("$id has an invalid answer", item.getString("correctAnswer") in setOf("A", "B", "C", "D"))
                }
                if (!item.isNull("diagramAssetReference")) {
                    val figure = assets.resolve("diagrams/${item.getString("diagramAssetReference")}.png")
                    assertTrue("$id is missing ${figure.name}", figure.isFile)
                    assertTrue(
                        "${figure.name} is missing its PNG signature",
                        figure.inputStream().use { it.readNBytes(pngSignature.size).contentEquals(pngSignature) },
                    )
                }
            }
        }
    }

    @Test
    fun mockExamSelectsExactlyOneActiveQuestionPerGroup() {
        val lengths = mapOf(LicenseElement.TECHNICIAN to 35, LicenseElement.GENERAL to 35, LicenseElement.EXTRA to 50)
        lengths.forEach { (element, length) ->
            val pool = load(element)
            val withdrawnIds = pool.withdrawnQuestions.map { it.id }.toSet()
            repeat(10) { seed ->
                val exam = MockExamGenerator.generate(pool, Random(seed))
                assertEquals(length, exam.size)
                assertEquals(length, exam.map { it.id.take(3) }.distinct().size)
                assertEquals(pool.activeQuestions.map { it.groupCode }.toSet(), exam.map { it.groupCode }.toSet())
                assertFalse(exam.any { it.withdrawn || it.id in withdrawnIds })
            }
        }
    }

    @Test
    fun mockExamRejectsMissingGroupEvenWithEnoughIndividualQuestions() {
        val pool = load(LicenseElement.GENERAL)
        val group = pool.activeQuestions.first().groupCode
        val missingGroup = pool.copy(questions = pool.questions.map {
            if (it.groupCode == group) it.copy(withdrawn = true) else it
        })
        assertTrue(missingGroup.activeQuestions.size > pool.element.examLength)
        assertThrows(IllegalArgumentException::class.java) { MockExamGenerator.generate(missingGroup) }
    }

    @Test
    fun examAndStudyCandidatesExcludeBothFormsOfWithdrawal() {
        val pool = load(LicenseElement.GENERAL)
        val flagged = pool.activeQuestions[0]
        val noticed = pool.activeQuestions[1]
        val updated = pool.copy(
            questions = pool.questions.map { if (it.id == flagged.id) it.copy(withdrawn = true) else it },
            withdrawnQuestions = pool.withdrawnQuestions + WithdrawnQuestion(noticed.id, true, null, pool.sourceUrl),
        )
        val excluded = setOf(flagged.id, noticed.id)
        assertTrue(updated.activeQuestions.none { it.id in excluded })
        assertTrue(MockExamGenerator.generate(updated).none { it.id in excluded })
    }

    @Test
    fun dailyQueuePutsOldestDueFirstThenUnseen() {
        val questions = load(LicenseElement.TECHNICIAN).activeQuestions.take(4)
        fun card(index: Int, dueAt: Long): SrsCardEntity {
            val question = questions[index]
            return SrsCardEntity(
                question.id, question.element.id, question.subelement, question.groupCode, nextReviewEpochMs = dueAt,
            )
        }
        val cards = listOf(card(0, 300), card(1, 200), card(3, 100))
        assertEquals(
            listOf(questions[3], questions[1], questions[2]),
            Sm2Scheduler.dailyQueue(questions, cards, now = 200),
        )
    }
}
