package com.shriverde.amateurradioexamcoach.data

import kotlin.math.roundToInt

object Sm2Scheduler {
    private const val DAY_MS = 86_400_000L

    fun review(card: SrsCardEntity, correct: Boolean, reviewedAt: Long): SrsCardEntity {
        // With binary grading, a correct answer is SM-2 quality 4 and a wrong answer is quality 2.
        val quality = if (correct) 4 else 2
        val difficulty = 5 - quality
        val repetitions = if (correct) card.repetitions + 1 else 0
        val intervalDays = when (repetitions) {
            0, 1 -> 1
            2 -> 6
            else -> (card.intervalDays * card.easeFactor).roundToInt()
        }
        val easeFactor = (card.easeFactor + 0.1 - difficulty * (0.08 + difficulty * 0.02))
            .coerceAtLeast(1.3)
        return card.copy(
            repetitions = repetitions,
            intervalDays = intervalDays,
            easeFactor = easeFactor,
            nextReviewEpochMs = reviewedAt + intervalDays * DAY_MS,
            totalAttempts = card.totalAttempts + 1,
            correctAttempts = card.correctAttempts + if (correct) 1 else 0,
        )
    }

    fun dailyQueue(
        activeQuestions: List<ExamQuestion>,
        cards: List<SrsCardEntity>,
        now: Long,
    ): List<ExamQuestion> {
        val cardsById = cards.associateBy { it.questionId }
        val (seen, unseen) = activeQuestions.partition { it.id in cardsById }
        val due = seen.filter { cardsById.getValue(it.id).nextReviewEpochMs <= now }
            .sortedBy { cardsById.getValue(it.id).nextReviewEpochMs }
        return due + unseen
    }
}
