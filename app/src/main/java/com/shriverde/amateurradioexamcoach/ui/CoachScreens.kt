package com.shriverde.amateurradioexamcoach.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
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
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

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
    var readinessElement by rememberSaveable { mutableStateOf(LicenseElement.TECHNICIAN) }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(scroll).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Button(onClick = onStudy, modifier = Modifier.fillMaxWidth()) { Text("Study") }
        OutlinedButton(onClick = onExam, modifier = Modifier.fillMaxWidth()) { Text("Timed mock exam") }
        OutlinedButton(onClick = onMissed, modifier = Modifier.fillMaxWidth()) {
            Text("Missed & review questions (${(dashboard.missedQuestionIds + dashboard.markedQuestionIds).size})")
        }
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
                val count = poolState.pools[area.element]?.activeQuestions?.size ?: 0
                ProgressCard(
                    area.label,
                    area.uniqueQuestions,
                    count,
                    area.accuracy,
                )
            }
            Text("Subelement Readiness", style = MaterialTheme.typography.titleLarge)
            Text("40% pool coverage · 60% answer accuracy")
            LicenseFilters(readinessElement) { readinessElement = it }
            dashboard.subelementReadiness.filter { it.element == readinessElement }.forEach { area ->
                Card {
                    Column(
                        Modifier.fillMaxWidth().padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(area.subelementCode, style = MaterialTheme.typography.titleMedium)
                        LinearProgressIndicator(progress = { area.readiness }, modifier = Modifier.fillMaxWidth())
                        Text(
                            "${(area.readiness * 100).roundToInt()}% ready · " +
                                "${area.seen}/${area.available} seen · ${(area.accuracy * 100).roundToInt()}% accuracy",
                        )
                        if (area.weakGroups.isNotEmpty()) {
                            Text(
                                "Weak groups: ${area.weakGroups.joinToString()}",
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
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
    var mode by rememberSaveable { mutableStateOf(PracticeMode.TOPIC) }
    var element by rememberSaveable { mutableStateOf(LicenseElement.TECHNICIAN) }
    var selectedTopics by remember { mutableStateOf(emptySet<String>()) }
    var questionCount by rememberSaveable { mutableStateOf(10) }
    var starting by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val pools by viewModel.poolState.collectAsState()
    val shuffle by viewModel.shuffleChoices.collectAsState()
    val topics = pools.pools[element]?.activeQuestions.orEmpty().distinctBy { it.topicId }.sortedBy { it.topicId }
    SetupContent(
        title = "Choose what to practice",
        description = if (mode == PracticeMode.SMART) {
            "Review due cards first, then unseen questions. Leave topics unselected to use the full pool."
        } else {
            "Leave topics unselected to include the full pool."
        },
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
        showCount = mode == PracticeMode.RANDOM || mode == PracticeMode.SMART,
        questionCount = questionCount,
        onQuestionCount = { questionCount = it },
        shuffle = shuffle,
        onShuffle = viewModel::setShuffleChoices,
        onStart = {
            starting = true
            scope.launch {
                try {
                    if (viewModel.startPractice(element, mode, selectedTopics, questionCount)) onStart()
                } finally {
                    starting = false
                }
            }
        },
        canStart = !starting && pools.pools[element] != null,
    )
}

@Composable
fun ExamSetupScreen(viewModel: CoachViewModel, onStart: () -> Unit) {
    var element by rememberSaveable { mutableStateOf(LicenseElement.TECHNICIAN) }
    val pools by viewModel.poolState.collectAsState()
    val scope = rememberCoroutineScope()
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("One question from each official exam group. Answer feedback appears after submission.")
        Text("License element", style = MaterialTheme.typography.titleMedium)
        LicenseFilters(element) { element = it }
        Text("${element.examLength} questions · ${element.examMinutes} minutes · ${element.passingScore} correct to pass")
        Button(
            onClick = {
                scope.launch {
                    if (viewModel.startPractice(element, PracticeMode.EXAM)) onStart()
                }
            },
            enabled = pools.pools[element] != null,
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Start timed exam") }
    }
}

@Composable
internal fun LicenseFilters(element: LicenseElement, onElement: (LicenseElement) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        LicenseElement.entries.forEach { option ->
            FilterChip(
                selected = element == option,
                onClick = { onElement(option) },
                label = { Text(option.label) },
            )
        }
    }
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
    canStart: Boolean,
    shuffle: Boolean,
    onShuffle: (Boolean) -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(title, style = MaterialTheme.typography.headlineSmall)
            Text(description)
            Text("Practice mode", style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(PracticeMode.TOPIC, PracticeMode.RANDOM, PracticeMode.SMART).forEach { option ->
                    FilterChip(
                        selected = mode == option,
                        onClick = { onMode(option) },
                        label = { Text(option.label) },
                    )
                }
            }
            Text("License element", style = MaterialTheme.typography.titleMedium)
            LicenseFilters(element, onElement)
            Row(
                Modifier.fillMaxWidth().sizeIn(minHeight = 48.dp)
                    .toggleable(value = shuffle, role = Role.Switch, onValueChange = onShuffle),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Shuffle Answer Choices")
                Switch(checked = shuffle, onCheckedChange = null)
            }
            if (showCount) {
                Text("Question count", style = MaterialTheme.typography.titleMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(5, 10, 20, 50).forEach { count ->
                        FilterChip(
                            selected = questionCount == count,
                            onClick = { onQuestionCount(count) },
                            label = { Text("$count") },
                        )
                    }
                }
            }
            if (topics.isNotEmpty()) {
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
        }
        Button(
            onClick = onStart,
            enabled = canStart,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
        ) {
            Text(if (mode == PracticeMode.SMART) "Start Daily Smart Queue" else "Start practice")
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
    val choices = state.currentChoices
    var showGrid by rememberSaveable(state.sessionId) { mutableStateOf(false) }
    var confirmSubmit by rememberSaveable(state.sessionId) { mutableStateOf(false) }
    val scroll = rememberScrollState()
    LaunchedEffect(state.sessionId, state.currentIndex) { scroll.scrollTo(0) }
    if (showGrid) {
        ExamQuestionGrid(
            state = state,
            onDismiss = { showGrid = false },
            onQuestion = {
                viewModel.goToExamQuestion(it)
                showGrid = false
            },
        )
    }
    if (confirmSubmit) {
        AlertDialog(
            onDismissRequest = { confirmSubmit = false },
            title = { Text("Submit exam?") },
            text = { Text("${state.selectedAnswers.size} of ${state.questions.size} questions answered.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmSubmit = false
                    viewModel.submitExam()
                }) { Text("Submit exam") }
            },
            dismissButton = {
                TextButton(onClick = { confirmSubmit = false }) { Text("Keep working") }
            },
        )
    }
    val locked = state.mode != PracticeMode.EXAM && state.isCurrentQuestionSubmitted
    val correct = state.isCurrentQuestionSubmitted && chosen == question.correctAnswer

    Column(
        Modifier.fillMaxSize().verticalScroll(scroll).padding(20.dp),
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
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { showGrid = true }) { Text("Question grid") }
                FilterChip(
                    selected = question.id in state.flaggedQuestionIds,
                    onClick = viewModel::toggleExamFlag,
                    label = { Text(if (question.id in state.flaggedQuestionIds) "Flagged" else "Flag question") },
                )
            }
        }
        Text(
            "Question ${state.currentIndex + 1} of ${state.questions.size} · ${question.id}",
            style = MaterialTheme.typography.labelLarge,
        )
        if (state.mode != PracticeMode.EXAM) Text(question.topic, style = MaterialTheme.typography.bodySmall)
        Text(question.questionText, style = MaterialTheme.typography.titleLarge)
        DiagramPreview(question)
        choices.forEachIndexed { index, answer ->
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
                Text("${displayLabel(index)}. ${answer.text}", modifier = Modifier.padding(start = 8.dp))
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
                    val correctIndex = choices.indexOfFirst { it.label == question.correctAnswer }
                    val selectedIndex = choices.indexOfFirst { it.label == chosen }
                    Text(
                        if (correct) "Correct" else "Incorrect",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    if (selectedIndex >= 0) {
                        Text("Your answer: ${displayLabel(selectedIndex)}. ${choices[selectedIndex].text}")
                    }
                    Text("Correct answer: ${displayLabel(correctIndex)}. ${choices[correctIndex].text}")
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
                Text(if (question.id in dashboard.markedQuestionIds) "Remove review mark" else "Mark for review")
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
                    onClick = { viewModel.goToExamQuestion(state.currentIndex + 1) },
                    enabled = state.currentIndex < state.questions.lastIndex,
                    modifier = Modifier.weight(1f),
                ) { Text("Next question") }
                Button(onClick = { confirmSubmit = true }, modifier = Modifier.weight(1f)) {
                    Text("Submit exam")
                }
            }
            if (state.currentIndex > 0) {
                OutlinedButton(
                    onClick = { viewModel.goToExamQuestion(state.currentIndex - 1) },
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
            DiagramPreview(question)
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

private fun displayLabel(index: Int): Char = 'A' + index

@Composable
fun MissedQuestionsScreen(viewModel: CoachViewModel, onStart: () -> Unit) {
    val dashboard by viewModel.dashboard.collectAsState()
    val pools by viewModel.poolState.collectAsState()
    val ids = dashboard.missedQuestionIds + dashboard.markedQuestionIds
    val scope = rememberCoroutineScope()
    val questions = pools.pools.values.flatMap { it.activeQuestions }.filter { it.id in ids }.sortedBy { it.id }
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
                            scope.launch {
                                if (viewModel.startPractice(element, PracticeMode.MISSED)) onStart()
                            }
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
            Text("${pool.activeQuestions.size} active questions · ${pool.withdrawnQuestions.size} withdrawn")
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
