package com.daily.routine;

import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

public class UnlockReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        if (!Intent.ACTION_USER_PRESENT.equals(intent.getAction())) return;

        RoutineState.ensureToday(context);
        RoutineState.processEndOfDay(context);
        AlarmReceiver.scheduleDayEnd(context);
        if (RoutineState.afterDeadline(context)) return;
        if (!RoutineState.activationReached(context) || RoutineState.allDone(context)) {
            if (!RoutineState.allDone(context)) AlarmReceiver.nextMorning(context);
            return;
        }

        SharedPreferences prefs = RoutineState.preferences(context);
        String today = RoutineState.todayKey();
        boolean firstUnlock = !today.equals(prefs.getString("unlock_notice_day", ""));
        boolean reminderWasDueWhileLocked =
            prefs.getBoolean("reminder_pending_unlock", false);
        long nextReminder = RoutineState.nextReminderMillis(context);
        boolean reminderIsDue = nextReminder > 0L
            && nextReminder <= System.currentTimeMillis();

        if (!firstUnlock && !reminderWasDueWhileLocked && !reminderIsDue) return;

        // A locked reminder is handled by the foreground service that was
        // started by the reminder alarm. It is already listening for unlock,
        // so do not try to start a second background service here.
        if (reminderWasDueWhileLocked) return;

        boolean posted = AlarmReceiver.show(context);
        if (posted) {
            SharedPreferences.Editor edit = prefs.edit()
                .putBoolean("reminder_pending_unlock", false);
            if (firstUnlock) edit.putString("unlock_notice_day", today);
            edit.apply();
        }
    }
}
