package com.example.focuslock.data.notifications

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.example.focuslock.domain.BlockRule
import com.example.focuslock.domain.FocusSession
import com.example.focuslock.domain.QuestPriority
import com.example.focuslock.domain.QuestTask
import com.example.focuslock.domain.RuleType
import com.example.focuslock.domain.SessionType
import com.example.focuslock.domain.repository.FocusSessionRepository
import com.example.focuslock.domain.repository.QuestTaskRepository
import com.example.focuslock.domain.repository.RuleRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId

class FocusAlarmScheduler(
    private val context: Context,
    private val ruleRepository: RuleRepository,
    private val questTaskRepository: QuestTaskRepository,
    private val focusSessionRepository: FocusSessionRepository
) {
    private val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    fun canScheduleExactAlarms(): Boolean {
        return if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }
    }

    private fun scheduleExact(timeMillis: Long, pendingIntent: PendingIntent) {
        if (canScheduleExactAlarms()) {
            alarmManager.setExactAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                timeMillis,
                pendingIntent
            )
        } else {
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                timeMillis,
                pendingIntent
            )
        }
    }

    // ================= SESSIONS DE FOCUS =================

    fun scheduleFocusSessionEnd(session: FocusSession) {
        val intent = Intent(context, FocusAlarmReceiver::class.java).apply {
            action = if (session.sessionType == SessionType.FOCUS_DEBT_MALUS) {
                FocusAlarmReceiver.ACTION_DEBT_SESSION_END
            } else {
                FocusAlarmReceiver.ACTION_FOCUS_SESSION_END
            }
            putExtra(FocusAlarmReceiver.EXTRA_ENTITY_ID, session.id)
        }
        val reqCode = session.id.hashCode()
        val pendingIntent = PendingIntent.getBroadcast(
            context, reqCode, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        scheduleExact(session.plannedEndAt.toEpochMilli(), pendingIntent)
    }

    fun cancelFocusSessionEnd(sessionId: String) {
        val intent = Intent(context, FocusAlarmReceiver::class.java).apply {
            action = FocusAlarmReceiver.ACTION_FOCUS_SESSION_END
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context, sessionId.hashCode(), intent, PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        pendingIntent?.let {
            alarmManager.cancel(it)
            it.cancel()
        }
    }

    // ================= TÂCHES & QUÊTES =================

    fun scheduleTaskDeadlines(task: QuestTask, now: Instant) {
        cancelTaskDeadlines(task.id)

        if (task.completedAt != null || task.isRoutineChecklistItem || task.dueAt == null) return
        if (!now.isBefore(task.dueAt)) return

        val overdueIntent = Intent(context, FocusAlarmReceiver::class.java).apply {
            action = FocusAlarmReceiver.ACTION_TASK_OVERDUE
            putExtra(FocusAlarmReceiver.EXTRA_ENTITY_ID, task.id)
        }
        val overduePi = PendingIntent.getBroadcast(
            context, task.id.hashCode(), overdueIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        scheduleExact(task.dueAt.toEpochMilli(), overduePi)

        if (task.priority == QuestPriority.P1) {
            val tMinus2h = task.dueAt.minusSeconds(7200)
            if (now.isBefore(tMinus2h)) {
                val pi2h = createDeadlinePi(task.id, FocusAlarmReceiver.ACTION_TASK_DUE_2H)
                scheduleExact(tMinus2h.toEpochMilli(), pi2h)
            }
            val tMinus30m = task.dueAt.minusSeconds(1800)
            if (now.isBefore(tMinus30m)) {
                val pi30m = createDeadlinePi(task.id, FocusAlarmReceiver.ACTION_TASK_DUE_30M)
                scheduleExact(tMinus30m.toEpochMilli(), pi30m)
            }
        } else if (task.priority == QuestPriority.P2) {
            val tMinus1h = task.dueAt.minusSeconds(3600)
            if (now.isBefore(tMinus1h)) {
                val pi1h = createDeadlinePi(task.id, FocusAlarmReceiver.ACTION_TASK_DUE_1H)
                scheduleExact(tMinus1h.toEpochMilli(), pi1h)
            }
        }
    }

    fun cancelTaskDeadlines(taskId: String) {
        val actions = listOf(
            FocusAlarmReceiver.ACTION_TASK_OVERDUE,
            FocusAlarmReceiver.ACTION_TASK_DUE_2H,
            FocusAlarmReceiver.ACTION_TASK_DUE_1H,
            FocusAlarmReceiver.ACTION_TASK_DUE_30M
        )
        for (action in actions) {
            val intent = Intent(context, FocusAlarmReceiver::class.java).apply { this.action = action }
            val reqCode = (taskId + action).hashCode()
            val pi = PendingIntent.getBroadcast(
                context, reqCode, intent, PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            )
            pi?.let {
                alarmManager.cancel(it)
                it.cancel()
            }
        }
        val oldPi = PendingIntent.getBroadcast(
            context, taskId.hashCode(), Intent(context, FocusAlarmReceiver::class.java).apply {
                action = FocusAlarmReceiver.ACTION_TASK_OVERDUE
            }, PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        oldPi?.let {
            alarmManager.cancel(it)
            it.cancel()
        }
    }

    private fun createDeadlinePi(taskId: String, actionStr: String): PendingIntent {
        val intent = Intent(context, FocusAlarmReceiver::class.java).apply {
            action = actionStr
            putExtra(FocusAlarmReceiver.EXTRA_ENTITY_ID, taskId)
        }
        return PendingIntent.getBroadcast(
            context, (taskId + actionStr).hashCode(), intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    // ================= RÈGLES =================

    fun scheduleRuleEvents(rule: BlockRule, now: Instant, zone: ZoneId) {
        cancelRuleEvents(rule.id)
        if (!rule.isEnabled) return

        when (rule.ruleType) {
            RuleType.SABBATICAL -> {
                rule.pauseUntil?.let { until ->
                    if (now.isBefore(until)) {
                        val intent = Intent(context, FocusAlarmReceiver::class.java).apply {
                            action = FocusAlarmReceiver.ACTION_SABBATICAL_END
                            putExtra(FocusAlarmReceiver.EXTRA_ENTITY_ID, rule.id)
                        }
                        val pi = PendingIntent.getBroadcast(
                            context, rule.id.hashCode(), intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                        )
                        scheduleExact(until.toEpochMilli(), pi)
                    }
                }
            }
            RuleType.ROUTINE -> {
                val startMins = rule.startTimeMinutes ?: return
                var nextOccurrence = now.atZone(zone).toLocalDate()
                var found = false
                
                // Cherche la prochaine occurrence (jusqu'à 7 jours)
                for (i in 0..7) {
                    if (com.example.focuslock.domain.DaysBitmask.isDayActive(rule.activeDaysBitmask, nextOccurrence.dayOfWeek)) {
                        val targetTime = nextOccurrence.atTime(startMins / 60, startMins % 60).atZone(zone).toInstant()
                        if (targetTime.isAfter(now)) {
                            val intent = Intent(context, FocusAlarmReceiver::class.java).apply {
                                action = FocusAlarmReceiver.ACTION_ROUTINE_START
                                putExtra(FocusAlarmReceiver.EXTRA_ENTITY_ID, rule.id)
                            }
                            val pi = PendingIntent.getBroadcast(
                                context, rule.id.hashCode(), intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                            )
                            scheduleExact(targetTime.toEpochMilli(), pi)
                            found = true
                            break
                        }
                    }
                    nextOccurrence = nextOccurrence.plusDays(1)
                }
            }
            else -> {}
        }
    }

    fun cancelRuleEvents(ruleId: String) {
        val actions = listOf(FocusAlarmReceiver.ACTION_SABBATICAL_END, FocusAlarmReceiver.ACTION_ROUTINE_START)
        for (action in actions) {
            val intent = Intent(context, FocusAlarmReceiver::class.java).apply { this.action = action }
            val pi = PendingIntent.getBroadcast(
                context, ruleId.hashCode(), intent, PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            )
            pi?.let {
                alarmManager.cancel(it)
                it.cancel()
            }
        }
    }

    // ================= COFFRE =================

    fun scheduleViewingWindowWarning(packageName: String, expiresAt: Instant) {
        cancelViewingWindowWarning()
        val warningTime = expiresAt.minusSeconds(30)
        if (Instant.now().isBefore(warningTime)) {
            val intent = Intent(context, FocusAlarmReceiver::class.java).apply {
                action = FocusAlarmReceiver.ACTION_VIEWING_WINDOW_WARNING
                putExtra(FocusAlarmReceiver.EXTRA_ENTITY_ID, packageName)
            }
            val pi = PendingIntent.getBroadcast(
                context, "view_warning".hashCode(), intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            scheduleExact(warningTime.toEpochMilli(), pi)
        }
    }

    fun cancelViewingWindowWarning() {
        val intent = Intent(context, FocusAlarmReceiver::class.java).apply {
            action = FocusAlarmReceiver.ACTION_VIEWING_WINDOW_WARNING
        }
        val pi = PendingIntent.getBroadcast(
            context, "view_warning".hashCode(), intent, PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        pi?.let {
            alarmManager.cancel(it)
            it.cancel()
        }
    }

    // ================= BOOT RESCHEDULE =================

    suspend fun rescheduleAllActive(now: Instant, zone: ZoneId) = withContext(Dispatchers.IO) {
        val activeSessions = focusSessionRepository.getRunningSessions()
        activeSessions.forEach { if (now.isBefore(it.plannedEndAt)) scheduleFocusSessionEnd(it) }

        val activeTasks = questTaskRepository.getAllTasks().filter { it.completedAt == null && it.dueAt != null && now.isBefore(it.dueAt) }
        activeTasks.forEach { scheduleTaskDeadlines(it, now) }

        val activeRules = ruleRepository.getAllRules().filter { it.isEnabled }
        activeRules.forEach { scheduleRuleEvents(it, now, zone) }
    }
}
