package com.shriverde.amateurradioexamcoach.ui

import androidx.activity.compose.BackHandler
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.padding
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CoachApp(viewModel: CoachViewModel) {
    val navController = rememberNavController()
    val navEntry by navController.currentBackStackEntryAsState()
    val route = navEntry?.destination?.route ?: "home"
    val snackbarHost = remember { SnackbarHostState() }
    val notice by viewModel.notice.collectAsState()
    val practice by viewModel.practice.collectAsState()
    val hasWorkbench = route == "study" ||
        (route == "question" && practice?.let { it.mode != PracticeMode.EXAM } == true)
    val examInProgress = route == "question" &&
        practice?.let { it.mode == PracticeMode.EXAM && !it.examSubmitted } == true
    var showWorkbench by rememberSaveable(route) { mutableStateOf(false) }
    var showExitExam by rememberSaveable(practice?.sessionId) { mutableStateOf(false) }
    BackHandler(enabled = examInProgress) { showExitExam = true }
    if (examInProgress && showExitExam) {
        AlertDialog(
            onDismissRequest = { showExitExam = false },
            title = { Text("Leave timed exam?") },
            text = { Text("Leaving ends this exam and discards its answers.") },
            confirmButton = {
                TextButton(onClick = {
                    showExitExam = false
                    viewModel.abandonExam()
                    navController.popBackStack()
                }) { Text("Leave exam") }
            },
            dismissButton = {
                TextButton(onClick = { showExitExam = false }) { Text("Keep working") }
            },
        )
    }
    if (hasWorkbench && showWorkbench) {
        RfWorkbenchModalSheet(onDismiss = { showWorkbench = false })
    }

    LaunchedEffect(notice) {
        notice?.let {
            snackbarHost.showSnackbar(it)
            viewModel.consumeNotice()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(if (route == "question" && practice?.mode == PracticeMode.EXAM) {
                        "Timed mock exam"
                    } else {
                        routeTitle(route)
                    })
                },
                actions = {
                    if (hasWorkbench) {
                        TextButton(onClick = { showWorkbench = true }) { Text("RF Workbench") }
                    }
                },
                navigationIcon = {
                    if (route != "home") {
                        IconButton(onClick = {
                            if (examInProgress) showExitExam = true else navController.popBackStack()
                        }) {
                            Text("Back", style = androidx.compose.material3.MaterialTheme.typography.labelLarge)
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHost) },
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = "home",
            modifier = Modifier.padding(padding),
        ) {
            composable("home") {
                HomeScreen(
                    viewModel,
                    onStudy = { navController.navigate("study") },
                    onExam = { navController.navigate("examSetup") },
                    onMissed = { navController.navigate("missed") },
                    onPools = { navController.navigate("pools") },
                    onSettings = { navController.navigate("settings") },
                )
            }
            composable("study") {
                StudySetupScreen(viewModel) {
                    navController.navigate("question")
                }
            }
            composable("examSetup") {
                ExamSetupScreen(viewModel) {
                    navController.navigate("question")
                }
            }
            composable("question") {
                QuestionScreen(
                    viewModel,
                    onFinish = { navController.popBackStack("home", inclusive = false) },
                    onExamResults = {
                        navController.navigate("examResults") {
                            popUpTo("question") { inclusive = true }
                        }
                    },
                )
            }
            composable("examResults") {
                ExamResultsScreen(viewModel, onHome = {
                    navController.popBackStack("home", inclusive = false)
                })
            }
            composable("missed") {
                MissedQuestionsScreen(viewModel) { navController.navigate("question") }
            }
            composable("pools") { PoolInformationScreen(viewModel) }
            composable("settings") { SettingsScreen(viewModel) }
        }
    }
}

private fun routeTitle(route: String): String = when (route) {
    "study" -> "Study setup"
    "examSetup" -> "Timed mock exam"
    "question" -> "Practice"
    "examResults" -> "Exam results"
    "missed" -> "Missed questions"
    "pools" -> "Question pools"
    "settings" -> "Settings & data"
    else -> "Amateur Radio Exam Coach"
}
