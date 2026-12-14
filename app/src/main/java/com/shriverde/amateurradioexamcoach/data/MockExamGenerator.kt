package com.shriverde.amateurradioexamcoach.data

import kotlin.random.Random

object MockExamGenerator {
    fun generate(pool: QuestionPool, random: Random = Random.Default): List<ExamQuestion> {
        val groups = pool.activeQuestions.groupBy { it.groupCode }
        require(groups.size == pool.element.examLength) {
            "${pool.element.label} requires ${pool.element.examLength} active exam groups. Found ${groups.size}."
        }
        return groups.values.map { it.random(random) }.shuffled(random)
    }
}
