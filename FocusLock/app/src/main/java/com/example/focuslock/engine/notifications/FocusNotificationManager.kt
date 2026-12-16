package com.example.focuslock.engine.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.focuslock.MainActivity
import com.example.focuslock.R

class FocusNotificationManager(private val context: Context) {
    companion object {
        const val CHANNEL_SESSIONS = "focus_sessions"
        const val CHANNEL_QUESTS = "quest_deadlines"
        const val CHANNEL_ROUTINES = "routine_reminders"
        const val CHANNEL_REWARDS = "gamification_rewards"
        
        const val NOTIF_ID_ACTIVE_SESSION = 1001
        const val NOTIF_ID_TEST = 9999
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
            "Rappels de Routine & Quotas",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Rappels pour tes routines matinales et avertissements de quotas"
        }

        val rewardsChannel = NotificationChannel(
            CHANNEL_REWARDS,
            "Récompenses de Gamification",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Félicitations pour tes niveaux et crédits de récréation"
        }

        manager.createNotificationChannels(listOf(sessionsChannel, questsChannel, routinesChannel, rewardsChannel))
    }

    fun areNotificationsEnabled(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun sendNotification(
        notificationId: Int,
        channelId: String,
        title: String,
        message: String,
        ongoing: Boolean = false,
        silent: Boolean = false,
        groupKey: String? = null
    ) {
        if (!areNotificationsEnabled()) return

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_stat_focus)
            .setContentTitle(title)
            .setContentText(message)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pendingIntent)
            .setAutoCancel(!ongoing)
            .setOngoing(ongoing)
            .setSilent(silent)

        if (groupKey != null) {
            builder.setGroup(groupKey)
        }

        try {
            NotificationManagerCompat.from(context).notify(notificationId, builder.build())
        } catch (e: SecurityException) {
            // Ignorer si la permission est perdue entre-temps
        }
    }

    fun cancel(notificationId: Int) {
        NotificationManagerCompat.from(context).cancel(notificationId)
    }
}
