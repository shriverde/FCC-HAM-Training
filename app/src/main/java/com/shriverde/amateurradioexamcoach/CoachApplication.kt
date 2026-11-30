package com.shriverde.amateurradioexamcoach

import android.app.Application
import androidx.room.Room
import com.shriverde.amateurradioexamcoach.data.CoachDatabase
import com.shriverde.amateurradioexamcoach.data.ProgressRepository
import com.shriverde.amateurradioexamcoach.data.QuestionPoolRepository

class CoachApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        val database = Room.databaseBuilder(
            applicationContext,
            CoachDatabase::class.java,
            CoachDatabase.DATABASE_NAME,
        ).build()
        container = AppContainer(
            poolRepository = QuestionPoolRepository(assets),
            progressRepository = ProgressRepository(database.progressDao()),
        )
    }
}

data class AppContainer(
    val poolRepository: QuestionPoolRepository,
    val progressRepository: ProgressRepository,
)
