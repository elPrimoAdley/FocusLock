package com.example.focuslock.data.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.focuslock.FocusLockApplication
import com.example.focuslock.domain.RuleType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class FocusAlarmReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "FocusAlarmReceiver"
        const val EXTRA_ENTITY_ID = "entity_id"

        const val ACTION_FOCUS_SESSION_END = "com.example.focuslock.ACTION_FOCUS_SESSION_END"
        const val ACTION_DEBT_SESSION_END = "com.example.focuslock.ACTION_DEBT_SESSION_END"
        const val ACTION_TASK_DUE_2H = "com.example.focuslock.ACTION_TASK_DUE_2H"
        const val ACTION_TASK_DUE_1H = "com.example.focuslock.ACTION_TASK_DUE_1H"
        const val ACTION_TASK_DUE_30M = "com.example.focuslock.ACTION_TASK_DUE_30M"
        const val ACTION_TASK_OVERDUE = "com.example.focuslock.ACTION_TASK_OVERDUE"
        const val ACTION_SABBATICAL_END = "com.example.focuslock.ACTION_SABBATICAL_END"
        const val ACTION_ROUTINE_START = "com.example.focuslock.ACTION_ROUTINE_START"
        const val ACTION_VIEWING_WINDOW_WARNING = "com.example.focuslock.ACTION_VIEWING_WINDOW_WARNING"
    }

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val entityId = intent.getStringExtra(EXTRA_ENTITY_ID)

        val app = context.applicationContext as? FocusLockApplication ?: return
        val container = app.container

        val pendingResult = goAsync()

        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val now = container.clock.instant()
                val gamification = container.gamificationStore.getSnapshot()
                val notifManager = container.notificationManager

                when (action) {
                    ACTION_FOCUS_SESSION_END, ACTION_DEBT_SESSION_END -> {
                        container.focusSessionRepository.completeExpiredSessions(now)
                        notifManager.cancel(com.example.focuslock.engine.notifications.FocusNotificationManager.NOTIF_ID_ACTIVE_SESSION)
                        
                        if (gamification.notifSessionsEnabled) {
                            val title = if (action == ACTION_DEBT_SESSION_END) "Dette de Focus remboursée !" else "Session terminée"
                            val msg = "Excellent travail, le verrouillage est levé."
                            notifManager.sendNotification(
                                notificationId = entityId.hashCode(),
                                channelId = com.example.focuslock.engine.notifications.FocusNotificationManager.CHANNEL_SESSIONS,
                                title = title,
                                message = msg
                            )
                        }
                    }

                    ACTION_TASK_DUE_2H, ACTION_TASK_DUE_1H, ACTION_TASK_DUE_30M, ACTION_TASK_OVERDUE -> {
                        if (entityId == null) return@launch
                        val task = container.questTaskRepository.getTaskById(entityId) ?: return@launch
                        if (task.completedAt != null) return@launch

                        if (action == ACTION_TASK_OVERDUE) {
                            container.gamificationCoordinator.applyOverdue(now)
                            // La notif de malus est gérée dans applyOverdue si nécessaire
                        } else if (gamification.notifDeadlinesEnabled) {
                            val timeStr = when (action) {
                                ACTION_TASK_DUE_2H -> "2 heures"
                                ACTION_TASK_DUE_1H -> "1 heure"
                                else -> "30 minutes"
                            }
                            notifManager.sendNotification(
                                notificationId = entityId.hashCode(),
                                channelId = com.example.focuslock.engine.notifications.FocusNotificationManager.CHANNEL_QUESTS,
                                title = "Échéance proche : [${task.priority.label}]",
                                message = "Il te reste $timeStr pour terminer : ${task.title}.",
                                groupKey = "focuslock_deadlines"
                            )
                        }
                    }

                    ACTION_SABBATICAL_END -> {
                        if (entityId == null) return@launch
                        val rules = container.ruleRepository.observeEnabledRules().first()
                        val rule = rules.find { it.id == entityId && it.ruleType == RuleType.SABBATICAL }
                        if (rule != null && gamification.notifRoutinesAndQuotasEnabled) {
                            notifManager.sendNotification(
                                notificationId = rule.id.hashCode(),
                                channelId = com.example.focuslock.engine.notifications.FocusNotificationManager.CHANNEL_ROUTINES,
                                title = "Fin de Pause Sabbatique",
                                message = "Tes règles reprennent le relais. Bon retour !"
                            )
                        }
                    }

                    ACTION_ROUTINE_START -> {
                        if (entityId == null) return@launch
                        val rules = container.ruleRepository.observeEnabledRules().first()
                        val rule = rules.find { it.id == entityId && it.ruleType == RuleType.ROUTINE }
                        if (rule != null) {
                            // Reprogramme le lendemain (le scheduler vérifiera les jours actifs)
                            container.alarmScheduler.scheduleRuleEvents(rule, now.plusSeconds(60), container.clock.zone)
                            
                            val tasks = container.questTaskRepository.getAllTasks()
                            val checklist = tasks.filter { it.isRoutineChecklistItem && it.parentRoutineId == rule.id }
                            val allDone = com.example.focuslock.domain.isRoutineChecklistCompleteToday(checklist, now, container.clock.zone)
                            
                            if (!allDone && gamification.notifRoutinesAndQuotasEnabled) {
                                notifManager.sendNotification(
                                    notificationId = rule.id.hashCode(),
                                    channelId = com.example.focuslock.engine.notifications.FocusNotificationManager.CHANNEL_ROUTINES,
                                    title = "C'est l'heure de ta routine",
                                    message = rule.title
                                )
                            }
                        }
                    }

                    ACTION_VIEWING_WINDOW_WARNING -> {
                        if (entityId == null) return@launch
                        if (gamification.viewingWindowPackage == entityId) {
                            val expiresAtMillis = gamification.viewingWindowExpiresAtTimestamp
                            if (expiresAtMillis != null && expiresAtMillis > now.toEpochMilli()) {
                                if (gamification.notifSessionsEnabled) {
                                    notifManager.sendNotification(
                                        notificationId = "view_warning".hashCode(),
                                        channelId = com.example.focuslock.engine.notifications.FocusNotificationManager.CHANNEL_SESSIONS,
                                        title = "Consultation du Coffre",
                                        message = "Plus que 30 secondes avant la fermeture de la fenêtre."
                                    )
                                }
                            }
                        }
                    }
                }
            } catch (t: Throwable) {
                Log.e(TAG, "Erreur dans onReceive", t)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
