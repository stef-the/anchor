package com.stefthe.anchor.app

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Full-screen page: clear of the system bars and keyboard, scrollable unless the page owns a lazy list. */
@Composable
internal fun Modifier.page(scroll: Boolean = true): Modifier =
    fillMaxSize()
        .safeDrawingPadding()
        .let { if (scroll) it.verticalScroll(rememberScrollState()) else it }
        .padding(16.dp)
