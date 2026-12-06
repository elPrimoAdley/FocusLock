package com.example.focuslock.engine.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context

class FocusNotificationManager(private val context: Context) {
    companion object {
        const val CHANNEL_SESSIONS = "focus_sessions"
        const val CHANNEL_QUESTS = "quest_deadlines"
        const val CHANNEL_ROUTINES = "routine_reminders"
    }

    fun createChannels() {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val sessionsChannel = NotificationChannel(
            CHANNEL_SESSIONS,
            "Sessions de Focus",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Fins de session et alertes d'expiration du Coffre"
        }

        val questsChannel = NotificationChannel(
            CHANNEL_QUESTS,
            "Échéances des Quêtes (P1/P2)",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Rappels avant l'échéance pour éviter la dette de focus"
        }

        val routinesChannel = NotificationChannel(
            CHANNEL_ROUTINES,
            "Rappels de Routine",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Rappels pour tes routines matinales ou du soir"
        }

        manager.createNotificationChannels(listOf(sessionsChannel, questsChannel, routinesChannel))
    }
}
