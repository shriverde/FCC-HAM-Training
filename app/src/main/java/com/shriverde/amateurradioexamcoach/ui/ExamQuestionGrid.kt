package com.shriverde.amateurradioexamcoach.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ExamQuestionGrid(
    state: PracticeState,
    onDismiss: () -> Unit,
    onQuestion: (Int) -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 16.dp)) {
            Text("Question grid", style = MaterialTheme.typography.titleLarge)
            val answered = state.selectedAnswers.size
            Text(
                "$answered answered · ${state.questions.size - answered} unanswered · " +
                    "${state.flaggedQuestionIds.size} flagged",
            )
            Text("Filled = answered  ·  Outlined = unanswered  ·  ⚑ = flagged")
            LazyVerticalGrid(
                columns = GridCells.Adaptive(56.dp),
                modifier = Modifier.fillMaxWidth().heightIn(max = 460.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                itemsIndexed(state.questions, key = { _, question -> question.id }) { index, question ->
                    val isAnswered = question.id in state.selectedAnswers
                    val isFlagged = question.id in state.flaggedQuestionIds
                    val isCurrent = index == state.currentIndex
                    FilterChip(
                        selected = isAnswered,
                        onClick = { onQuestion(index) },
                        label = {
                            Text("${index + 1}${if (isFlagged) "⚑" else ""}", maxLines = 1)
                        },
                        border = when {
                            isCurrent -> BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                            isAnswered -> null
                            else -> BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                        },
                        modifier = Modifier.semantics {
                            stateDescription = buildString {
                                append(if (isAnswered) "Answered" else "Unanswered")
                                if (isFlagged) append(", flagged")
                                if (isCurrent) append(", current question")
                            }
                        },
                    )
                }
            }
        }
    }
}
