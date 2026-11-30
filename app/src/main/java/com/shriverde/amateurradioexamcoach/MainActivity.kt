package com.shriverde.amateurradioexamcoach

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.viewmodel.compose.viewModel
import com.shriverde.amateurradioexamcoach.ui.CoachApp
import com.shriverde.amateurradioexamcoach.ui.CoachViewModel
import com.shriverde.amateurradioexamcoach.ui.theme.CoachTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            CoachTheme {
                val viewModel: CoachViewModel = viewModel()
                CoachApp(viewModel)
            }
        }
    }
}
