package com.android.applocker.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Composable
import com.android.axion.compose.preferences.ExpressiveShapes as AxionExpressiveShapes
import com.android.axion.compose.theme.AxionTheme

val ExpressiveShapes: Shapes = AxionExpressiveShapes

@Composable
fun AppLockerTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    AxionTheme(
        darkTheme = darkTheme,
        content = content,
    )
}
