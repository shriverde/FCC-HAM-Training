package com.shriverde.amateurradioexamcoach.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = Color(0xFF174A7E),
    onPrimary = Color.White,
    secondary = Color(0xFF385F73),
    onSecondary = Color.White,
    error = Color(0xFF9B1C1C),
    onError = Color.White,
)

@Composable
fun CoachTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LightColors,
        content = content,
    )
}
