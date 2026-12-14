package com.shriverde.amateurradioexamcoach.data

import org.junit.Assert.assertEquals
import org.junit.Test

class Sm2SchedulerTest {
    private val seed = SrsCardEntity("T1A01", "TECHNICIAN", "T1", "T1A")
    private val day = 86_400_000L
    private val now = 1_700_000_000_000L

    @Test
    fun correctIntervalsGrowFromOneToSixToFifteenDays() {
        val first = Sm2Scheduler.review(seed, correct = true, reviewedAt = now)
        val second = Sm2Scheduler.review(first, correct = true, reviewedAt = first.nextReviewEpochMs)
        val third = Sm2Scheduler.review(second, correct = true, reviewedAt = second.nextReviewEpochMs)

        assertEquals(listOf(1, 6, 15), listOf(first.intervalDays, second.intervalDays, third.intervalDays))
        assertEquals(now + (1 + 6 + 15) * day, third.nextReviewEpochMs)
        assertEquals(3, third.repetitions)
        assertEquals(3, third.totalAttempts)
        assertEquals(3, third.correctAttempts)
    }

    @Test
    fun incorrectAnswerResetsRepetitionsAndSchedulesTomorrow() {
        val learned = seed.copy(repetitions = 3, intervalDays = 15, totalAttempts = 3, correctAttempts = 3)
        val lapse = Sm2Scheduler.review(learned, correct = false, reviewedAt = now)
        assertEquals(0, lapse.repetitions)
        assertEquals(1, lapse.intervalDays)
        assertEquals(now + day, lapse.nextReviewEpochMs)
        assertEquals(2.18, lapse.easeFactor, 0.000001)
        assertEquals(4, lapse.totalAttempts)
        assertEquals(3, lapse.correctAttempts)

        val relearn = Sm2Scheduler.review(lapse, correct = true, reviewedAt = lapse.nextReviewEpochMs)
        assertEquals(1, relearn.repetitions)
        assertEquals(1, relearn.intervalDays)
    }

    @Test
    fun repeatedLapsesDoNotReduceEaseBelowMinimum() {
        val failed = (1..10).fold(seed) { card, _ ->
            Sm2Scheduler.review(card, correct = false, reviewedAt = now)
        }
        assertEquals(1.3, failed.easeFactor, 0.000001)
        assertEquals(0, failed.correctAttempts)
    }
}
