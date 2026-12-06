package com.example.focuslock.domain.detector

import kotlinx.coroutines.flow.Flow

data class ForegroundAppEvent(
    val packageName: String,
    val className: String?
)

interface ForegroundAppDetector {
    /**
     * Émet chaque événement de package passant au premier plan (hors système/clavier).
     */
    val foregroundPackages: Flow<ForegroundAppEvent>
}