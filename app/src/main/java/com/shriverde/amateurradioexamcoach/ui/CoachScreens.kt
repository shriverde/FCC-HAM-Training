package com.shriverde.amateurradioexamcoach.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.Image
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.shriverde.amateurradioexamcoach.data.ExamQuestion
import com.shriverde.amateurradioexamcoach.data.LicenseElement
import com.shriverde.amateurradioexamcoach.data.QuestionPool
import java.io.IOException
import kotlinx.coroutines.delay

@Composable
fun HomeScreen(
    viewModel: CoachViewModel,
    onStudy: () -> Unit,
    onExam: () -> Unit,
    onMissed: () -> Unit,
    onPools: () -> Unit,
    onSettings: () -> Unit,
) {
    val dashboard by viewModel.dashboard.collectAsState()
    val poolState by viewModel.poolState.collectAsState()
    val scroll = rememberScrollState()

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(scroll).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("Your study dashboard", style = MaterialTheme.typography.headlineSmall)
        if (poolState.isLoading) {
            Text("Loading official question pools…")
        } else if (poolState.error != null) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                Text(
                    poolState.error.orEmpty(),
                    modifier = Modifier.padding(16.dp),
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                MetricCard(
                    "Accuracy",
                    "${(dashboard.accuracy * 100).toInt()}%",
                    "${dashboard.correctAttempts} correct of ${dashboard.attemptedQuestions} attempts",
                    Modifier.weight(1f),
                )
                MetricCard(
                    "Questions seen",
                    "${dashboard.uniqueQuestions}",
                    "of ${dashboard.availableQuestions} active questions",
                    Modifier.weight(1f),
                )
            }
            Text("Progress by license element", style = MaterialTheme.typography.titleLarge)
            dashboard.elementAccuracy.forEach { area ->
                val count = poolState.pools[area.element]?.questions?.size ?: 0
                ProgressCard(
                    area.label,
                    area.uniqueQuestions,
                    count,
                    area.accuracy,
                )
            }
            Text("Suggested next topics", style = MaterialTheme.typography.titleLarge)
            val weakAreas = dashboard.subelementAccuracy.filter { it.attempted > 0 }.take(4)
            if (weakAreas.isEmpty()) {
                Text("Start a practice session to get personalized topic suggestions.")
            } else {
                weakAreas.forEach { area ->
                    Text("${area.label}: ${(area.accuracy * 100).toInt()}% accuracy (${area.attempted} attempts)")
                }
            }
            Text("Accuracy by subelement", style = MaterialTheme.typography.titleLarge)
            if (dashboard.subelementAccuracy.isEmpty()) {
                Text("Subelement scores appear after your first attempt.")
            } else {
                dashboard.subelementAccuracy.forEach { area ->
                    Text("${area.label}: ${(area.accuracy * 100).toInt()}% (${area.attempted} attempts)")
                }
            }
            Text("Recent sessions", style = MaterialTheme.typography.titleLarge)
            if (dashboard.recentSessions.isEmpty()) {
                Text("Your practice and exam sessions will appear here.")
            } else {
                dashboard.recentSessions.take(5).forEach { session ->
                    val element = LicenseElement.fromId(session.element)?.label ?: session.element
                    val mode = PracticeMode.entries.firstOrNull { it.name == session.mode }?.label ?: session.mode
                    Text(
                        "$mode · $element · " +
                            "${session.score}/${session.totalQuestions} · ${formatDate(session.startedAt)}",
                    )
                }
            }
        }

        Text("Study", style = MaterialTheme.typography.titleLarge)
        Button(onClick = onStudy, modifier = Modifier.fillMaxWidth()) { Text("Study or random practice") }
        OutlinedButton(onClick = onExam, modifier = Modifier.fillMaxWidth()) { Text("Exam simulation") }
        OutlinedButton(onClick = onMissed, modifier = Modifier.fillMaxWidth()) {
            Text("Missed & review questions (${(dashboard.missedQuestionIds + dashboard.markedQuestionIds).size})")
        }
        OutlinedButton(onClick = onPools, modifier = Modifier.fillMaxWidth()) { Text("Pool information") }
        OutlinedButton(onClick = onSettings, modifier = Modifier.fillMaxWidth()) { Text("Settings & data") }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun MetricCard(title: String, value: String, details: String, modifier: Modifier = Modifier) {
    Card(modifier = modifier) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.labelLarge)
            Text(value, style = MaterialTheme.typography.headlineMedium)
            Text(details, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun ProgressCard(title: String, attempted: Int, available: Int, accuracy: Float) {
    Card {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            LinearProgressIndicator(
                progress = { if (available == 0) 0f else (attempted.toFloat() / available).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth(),
            )
            Text("$attempted of $available questions attempted · ${(accuracy * 100).toInt()}% accuracy")
        }
    }
}

@Composable
fun StudySetupScreen(viewModel: CoachViewModel, onStart: () -> Unit) {
    var mode by remember { mutableStateOf(PracticeMode.TOPIC) }
    var element by remember { mutableStateOf(LicenseElement.TECHNICIAN) }
    var selectedTopics by remember { mutableStateOf(emptySet<String>()) }
    var questionCount by remember { mutableStateOf(10) }
    val pools by viewModel.poolState.collectAsState()
    val topics = pools.pools[element]?.questions.orEmpty().distinctBy { it.topicId }.sortedBy { it.topicId }
    SetupContent(
        title = "Choose what to practice",
        description = "Study one topic at a time or make a random question set. Leave topics unselected to include the full pool.",
        mode = mode,
        onMode = { mode = it },
        element = element,
        onElement = {
            element = it
            selectedTopics = emptySet()
        },
        topics = topics,
        selectedTopics = selectedTopics,
        onTopic = { topic ->
            selectedTopics = if (topic in selectedTopics) selectedTopics - topic else selectedTopics + topic
        },
        showCount = mode == PracticeMode.RANDOM,
        questionCount = questionCount,
        onQuestionCount = { questionCount = it },
        onStart = {
            if (viewModel.startPractice(element, mode, selectedTopics, questionCount)) onStart()
        },
        isLoading = pools.isLoading,
    )
}

@Composable
fun ExamSetupScreen(viewModel: CoachViewModel, onStart: () -> Unit) {
    var element by remember { mutableStateOf(LicenseElement.TECHNICIAN) }
    var selectedTopics by remember { mutableStateOf(emptySet<String>()) }
    val pools by viewModel.poolState.collectAsState()
    val topics = pools.pools[element]?.questions.orEmpty().distinctBy { it.topicId }.sortedBy { it.topicId }
    val selectedPool = pools.pools[element]
    SetupContent(
        title = "Exam simulation",
        description = "A timed exam uses the official exam length and passing score. Answers and explanations stay hidden until submission.",
        mode = PracticeMode.EXAM,
        onMode = {},
        element = element,
        onElement = {
            element = it
            selectedTopics = emptySet()
        },
        topics = topics,
        selectedTopics = selectedTopics,
        onTopic = { topic ->
            selectedTopics = if (topic in selectedTopics) selectedTopics - topic else selectedTopics + topic
        },
        showCount = false,
        questionCount = 0,
        onQuestionCount = {},
        onStart = {
            if (viewModel.startPractice(element, PracticeMode.EXAM, selectedTopics)) onStart()
        },
        isLoading = pools.isLoading,
        details = selectedPool?.let {
            "${element.examLength} questions · ${element.examMinutes} minutes · " +
                "pass with ${element.passingScore} correct"
        },
    )
}

@Composable
private fun SetupContent(
    title: String,
    description: String,
    mode: PracticeMode,
    onMode: (PracticeMode) -> Unit,
    element: LicenseElement,
    onElement: (LicenseElement) -> Unit,
    topics: List<ExamQuestion>,
    selectedTopics: Set<String>,
    onTopic: (String) -> Unit,
    showCount: Boolean,
    questionCount: Int,
    onQuestionCount: (Int) -> Unit,
    onStart: () -> Unit,
    isLoading: Boolean,
    details: String? = null,
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(title, style = MaterialTheme.typography.headlineSmall)
        Text(description)
        if (mode != PracticeMode.EXAM) {
            Text("Practice mode", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(PracticeMode.TOPIC, PracticeMode.RANDOM).forEach { option ->
                    FilterChip(
                        selected = mode == option,
                        onClick = { onMode(option) },
                        label = { Text(option.label) },
                    )
                }
            }
        }
        Text("License element", style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LicenseElement.entries.forEach { option ->
                FilterChip(
                    selected = element == option,
                    onClick = { onElement(option) },
                    label = { Text(option.label) },
                )
            }
        }
        details?.let { Text(it, style = MaterialTheme.typography.titleMedium) }
        if (isLoading) {
            Text("Loading available topics…")
        } else {
            Text("Optional topic filters", style = MaterialTheme.typography.titleMedium)
            topics.forEach { question ->
                val checked = question.topicId in selectedTopics
                Row(
                    Modifier.fillMaxWidth().sizeIn(minHeight = 56.dp)
                        .selectable(
                            selected = checked,
                            role = Role.Checkbox,
                            onClick = { onTopic(question.topicId) },
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = checked, onCheckedChange = { onTopic(question.topicId) })
                    Column {
                        Text(question.topicId, fontWeight = FontWeight.SemiBold)
                        Text(question.topic, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        if (showCount) {
            Text("Question count", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(5, 10, 20, 50).forEach { count ->
                    FilterChip(
                        selected = questionCount == count,
                        onClick = { onQuestionCount(count) },
                        label = { Text("$count") },
                    )
                }
            }
        }
        Button(onClick = onStart, enabled = !isLoading, modifier = Modifier.fillMaxWidth()) {
            Text(if (mode == PracticeMode.EXAM) "Start timed exam" else "Start practice")
        }
    }
}

@Composable
fun QuestionScreen(
    viewModel: CoachViewModel,
    onFinish: () -> Unit,
    onExamResults: () -> Unit,
) {
    val practice by viewModel.practice.collectAsState()
    val dashboard by viewModel.dashboard.collectAsState()
    val context = LocalContext.current

    LaunchedEffect(practice?.sessionId, practice?.mode) {
        val current = practice ?: return@LaunchedEffect
        if (current.mode == PracticeMode.EXAM && !current.examSubmitted) {
            while (viewModel.practice.value?.examSubmitted == false) {
                delay(1_000)
                viewModel.tickExamTimer()
            }
        }
    }

    val state = practice
    if (state == null) {
        Column(Modifier.fillMaxSize().padding(20.dp)) {
            Text("No practice session is active. Return to the dashboard and choose a session.")
        }
        return
    }
    if (state.mode == PracticeMode.EXAM && state.examSubmitted) {
        LaunchedEffect(state.sessionId) { onExamResults() }
        return
    }
    val question = state.currentQuestion
    val chosen = state.selectedAnswers[question.id]
    val locked = state.mode != PracticeMode.EXAM && state.isCurrentQuestionSubmitted
    val correct = state.isCurrentQuestionSubmitted && chosen == question.correctAnswer

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            "${question.element.label} · ${state.mode.label}",
            style = MaterialTheme.typography.titleMedium,
        )
        if (state.mode == PracticeMode.EXAM) {
            Text(
                "Time remaining: ${formatTime(state.remainingSeconds ?: 0)}",
                style = MaterialTheme.typography.titleLarge,
                color = if ((state.remainingSeconds ?: 0) < 300) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.primary,
            )
        }
        Text(
            "Question ${state.currentIndex + 1} of ${state.questions.size} · ${question.id}",
            style = MaterialTheme.typography.labelLarge,
        )
        Text(question.topic, style = MaterialTheme.typography.bodySmall)
        Text(question.questionText, style = MaterialTheme.typography.titleLarge)
        question.diagramAssetReference?.let { DiagramImage(it) }
        question.choices.forEach { answer ->
            Row(
                Modifier.fillMaxWidth().sizeIn(minHeight = 56.dp)
                    .selectable(
                        selected = chosen == answer.label,
                        enabled = !locked && !state.examSubmitted,
                        role = Role.RadioButton,
                        onClick = { viewModel.selectAnswer(answer.label) },
                    )
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(
                    selected = chosen == answer.label,
                    onClick = null,
                    enabled = !locked && !state.examSubmitted,
                )
                Text("${answer.label}. ${answer.text}", modifier = Modifier.padding(start = 8.dp))
            }
        }

        if (locked) {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = if (correct) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.errorContainer,
                ),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val correctChoice = question.choices.first { it.label == question.correctAnswer }
                    Text(
                        if (correct) "Correct" else {
                            "Not quite. The correct answer is ${correctChoice.label}. ${correctChoice.text}"
                        },
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        "Your answer: " +
                            (chosen?.let { label ->
                                "$label. ${question.choices.first { it.label == label }.text}"
                            } ?: "Not answered"),
                    )
                    Text("Correct answer: ${correctChoice.label}. ${correctChoice.text}")
                    question.explanation?.let { Text("Study explanation: $it") }
                        ?: Text("Study explanation: NCVEC does not publish an explanation for this question.")
                    Text("Official source: ${question.sourceUrl}", style = MaterialTheme.typography.bodySmall)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        if (state.currentIndex == state.questions.lastIndex) {
                            viewModel.nextQuestion()
                            onFinish()
                        } else {
                            viewModel.nextQuestion()
                        }
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(if (state.currentIndex == state.questions.lastIndex) "Finish practice" else "Next question")
                }
                OutlinedButton(onClick = viewModel::retryCurrentQuestion) { Text("Retry") }
            }
            OutlinedButton(onClick = viewModel::markCurrentForReview, modifier = Modifier.fillMaxWidth()) {
                Text(
                if (question.id in dashboard.markedQuestionIds) {
                        "Remove review mark"
                    } else {
                        "Mark for review"
                    },
                )
            }
            OutlinedButton(
                onClick = {
                    if (!openSource(context, question.sourceUrl)) {
                        viewModel.showMessage("No browser is available to open the official source.")
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("View official source") }
        } else if (state.mode == PracticeMode.EXAM) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        viewModel.nextExamQuestion()
                    },
                    enabled = state.currentIndex < state.questions.lastIndex,
                    modifier = Modifier.weight(1f),
                ) { Text("Next question") }
                Button(onClick = viewModel::submitExam, modifier = Modifier.weight(1f)) {
                    Text("Submit exam")
                }
            }
            if (state.currentIndex > 0) {
                OutlinedButton(
                    onClick = { viewModel.previousQuestion() },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Previous question") }
            }
        } else {
            Button(
                onClick = viewModel::submitStudyAnswer,
                enabled = chosen != null,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Submit answer") }
        }
    }
}

@Composable
fun ExamResultsScreen(viewModel: CoachViewModel, onHome: () -> Unit) {
    val state by viewModel.practice.collectAsState()
    val exam = state
    if (exam == null || !exam.examSubmitted) {
        Column(Modifier.fillMaxSize().padding(20.dp)) {
            Text("No completed exam is available to review.")
            Button(onClick = onHome) { Text("Return home") }
        }
        return
    }
    val score = exam.examScore ?: 0
    val passed = score >= exam.element.passingScore
    val context = LocalContext.current
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            if (passed) "Practice exam passed" else "Keep studying",
            style = MaterialTheme.typography.headlineSmall,
        )
        Text(
            "$score of ${exam.element.examLength} correct · " +
                "passing score ${exam.element.passingScore}",
            style = MaterialTheme.typography.titleLarge,
        )
        exam.questions.forEach { question ->
            AnswerReviewCard(
                question = question,
                selectedAnswer = exam.selectedAnswers[question.id],
                onSource = {
                    if (!openSource(context, question.sourceUrl)) {
                        viewModel.showMessage("No browser is available to open the official source.")
                    }
                },
            )
        }
        Button(onClick = onHome, modifier = Modifier.fillMaxWidth()) { Text("Return to dashboard") }
    }
}

@Composable
private fun AnswerReviewCard(
    question: ExamQuestion,
    selectedAnswer: String?,
    onSource: () -> Unit,
) {
    Card {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("${question.id} · ${question.topicId}", style = MaterialTheme.typography.labelLarge)
            Text(question.questionText, style = MaterialTheme.typography.titleMedium)
            Text(
                "Your answer: " + (selectedAnswer?.let { label ->
                    "$label. ${question.choices.first { it.label == label }.text}"
                } ?: "Not answered"),
            )
            val correctChoice = question.choices.first { it.label == question.correctAnswer }
            Text("Correct answer: ${correctChoice.label}. ${correctChoice.text}")
            question.explanation?.let { Text("Study explanation: $it") }
                ?: Text("Study explanation: NCVEC does not publish an explanation for this question.")
            TextButton(onClick = onSource) { Text("View official source") }
        }
    }
}

@Composable
private fun DiagramImage(reference: String) {
    val context = LocalContext.current
    val image = remember(reference) {
        try {
            context.assets.open("diagrams/$reference.png").use { stream ->
                BitmapFactory.decodeStream(stream)?.asImageBitmap()
            }
        } catch (_: IOException) {
            null
        }
    }
    if (image == null) {
        Text("The official diagram $reference is unavailable in this app build.")
    } else {
        Image(
            bitmap = image,
            contentDescription = "Official NCVEC diagram $reference",
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp),
        )
    }
}

@Composable
fun MissedQuestionsScreen(viewModel: CoachViewModel, onStart: () -> Unit) {
    val dashboard by viewModel.dashboard.collectAsState()
    val pools by viewModel.poolState.collectAsState()
    val ids = dashboard.missedQuestionIds + dashboard.markedQuestionIds
    val questions = pools.pools.values.flatMap { it.questions }.filter { it.id in ids }.sortedBy { it.id }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Missed & review questions", style = MaterialTheme.typography.headlineSmall)
        Text("Includes questions answered incorrectly and questions you marked to review.")
        if (questions.isEmpty()) {
            Text("No missed or marked questions yet.")
        } else {
            LicenseElement.entries.forEach { element ->
                val elementQuestions = questions.filter { it.element == element }
                if (elementQuestions.isNotEmpty()) {
                    Text("${element.label} · ${elementQuestions.size} questions", style = MaterialTheme.typography.titleMedium)
                    Button(
                        onClick = {
                            if (viewModel.startPractice(element, PracticeMode.MISSED)) onStart()
                        },
                    ) { Text("Practice ${element.label} missed questions") }
                }
            }
            questions.forEach { question ->
                Card {
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text("${question.id} · ${question.topicId}", fontWeight = FontWeight.SemiBold)
                        Text(question.questionText)
                    }
                }
            }
        }
    }
}

@Composable
fun PoolInformationScreen(viewModel: CoachViewModel) {
    val pools by viewModel.poolState.collectAsState()
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("Official NCVEC question pools", style = MaterialTheme.typography.headlineSmall)
        Text("Pool files are bundled in the app. No network connection is required to study.")
        pools.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        pools.pools.values.sortedBy { it.element.ordinal }.forEach { pool ->
            PoolCard(pool)
        }
    }
}

@Composable
private fun PoolCard(pool: QuestionPool) {
    Card {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(pool.element.label, style = MaterialTheme.typography.titleLarge)
            Text("Active pool version: ${pool.version}")
            Text("Effective ${pool.effectiveFrom} through ${pool.effectiveTo}")
            Text("Published errata applied through ${pool.errataAsOf}")
            Text("Status: Bundled offline pool")
            Text("${pool.questions.size} active questions · ${pool.withdrawnQuestions.size} withdrawn")
            Text("Withdrawn questions are excluded from practice and exam simulations.")
            if (pool.withdrawnQuestions.isNotEmpty()) {
                Text(
                    "Withdrawn IDs: ${pool.withdrawnQuestions.joinToString { item ->
                        "${item.id} (${item.noticeDate ?: "notice date not specified"})"
                    }}",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Text(pool.sourceUrl, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
fun SettingsScreen(viewModel: CoachViewModel) {
    val context = LocalContext.current
    var showClearDialog by remember { mutableStateOf(false) }
    var pendingImport by remember { mutableStateOf<Pair<Uri, Boolean>?>(null) }
    val exportJson = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri -> uri?.let { viewModel.exportProgress(it, asCsv = false) } }
    val exportCsv = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv"),
    ) { uri -> uri?.let { viewModel.exportProgress(it, asCsv = true) } }
    val importFile = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        uri?.let {
            val mime = context.contentResolver.getType(it).orEmpty()
            val csv = mime.contains("csv", ignoreCase = true) ||
                it.lastPathSegment?.endsWith(".csv", ignoreCase = true) == true
            pendingImport = it to csv
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Settings & data", style = MaterialTheme.typography.headlineSmall)
        Text("Study data stays on this device. The app does not use accounts or send progress to a server.")
        Text("Local database: ${context.getDatabasePath("amateur_radio_exam_coach.db").absolutePath}")
        Button(onClick = { exportJson.launch("amateur-radio-progress.json") }, modifier = Modifier.fillMaxWidth()) {
            Text("Export progress as JSON")
        }
        OutlinedButton(onClick = { exportCsv.launch("amateur-radio-progress.csv") }, modifier = Modifier.fillMaxWidth()) {
            Text("Export progress as CSV")
        }
        OutlinedButton(
            onClick = { importFile.launch(arrayOf("application/json", "text/csv", "text/comma-separated-values")) },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Import progress (JSON or CSV)") }
        OutlinedButton(onClick = { showClearDialog = true }, modifier = Modifier.fillMaxWidth()) {
            Text("Clear all local progress")
        }
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text("Clear local progress?") },
            text = { Text("This permanently removes attempts, review marks, and quiz history from this device.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearDialog = false
                        viewModel.clearProgress()
                    },
                ) { Text("Clear progress") }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) { Text("Cancel") }
            },
        )
    }

    pendingImport?.let { (uri, isCsv) ->
        AlertDialog(
            onDismissRequest = { pendingImport = null },
            title = { Text("Replace local progress?") },
            text = { Text("Importing this file replaces the attempts, review marks, and quiz history on this device.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingImport = null
                        viewModel.importProgress(uri, isCsv)
                    },
                ) { Text("Import and replace") }
            },
            dismissButton = {
                TextButton(onClick = { pendingImport = null }) { Text("Cancel") }
            },
        )
    }
}

private fun openSource(context: android.content.Context, url: String): Boolean {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        return true
    } catch (_: ActivityNotFoundException) {
        return false
    }
}

private fun formatTime(seconds: Int): String =
    "%02d:%02d".format(seconds.coerceAtLeast(0) / 60, seconds.coerceAtLeast(0) % 60)

private fun formatDate(timestamp: Long): String =
    java.text.SimpleDateFormat("MMM d, yyyy", java.util.Locale.getDefault())
        .format(java.util.Date(timestamp))
