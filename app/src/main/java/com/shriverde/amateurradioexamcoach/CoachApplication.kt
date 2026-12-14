package com.shriverde.amateurradioexamcoach

import android.app.Application
import androidx.room.Room
import com.shriverde.amateurradioexamcoach.data.CoachDatabase
import com.shriverde.amateurradioexamcoach.data.ProgressRepository
import com.shriverde.amateurradioexamcoach.data.QuestionPoolRepository
import com.shriverde.amateurradioexamcoach.data.SrsDatabase
import com.shriverde.amateurradioexamcoach.data.SrsRepository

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
        val srsDatabase = Room.databaseBuilder(
            applicationContext,
            SrsDatabase::class.java,
            SrsDatabase.DATABASE_NAME,
        ).build()
        val progress = ProgressRepository(database.progressDao())
        container = AppContainer(
            poolRepository = QuestionPoolRepository(assets),
            progressRepository = progress,
            srsRepository = SrsRepository(srsDatabase.srsDao(), progress),
        )
    }
}

data class AppContainer(
    val poolRepository: QuestionPoolRepository,
    val progressRepository: ProgressRepository,
    val srsRepository: SrsRepository,
)
