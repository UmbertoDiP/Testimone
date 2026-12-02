package com.genoma.shiftrecorder.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * Unico punto che riserva la parte alta del telefono (status bar, notch, foro camera)
 * e la parte bassa (barra di navigazione, tastiera).
 *
 * Modello: ogni schermata si disegna dentro questo riquadro e non aggiunge padding di
 * sistema per conto suo. Prima ogni schermata lo faceva a mano e chi se ne dimenticava
 * finiva sotto gli indicatori di batteria.
 */
@Composable
fun AppFrame(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing),
            content = content,
        )
    }
}
