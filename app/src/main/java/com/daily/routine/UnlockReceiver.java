package com.daily.routine;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

public class UnlockReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        if (!Intent.ACTION_USER_PRESENT.equals(intent.getAction())) return;

        RoutineState.ensureToday(context);
        if (!RoutineState.activationReached(context) || RoutineState.allDone(context)) {
            if (!RoutineState.allDone(context)) AlarmReceiver.nextMorning(context);
            return;
        }

        SharedPreferences prefs = RoutineState.preferences(context);
        String today = RoutineState.todayKey();
        if (today.equals(prefs.getString("unlock_notice_day", ""))) return;

        // Mark only after confirming that a reminder can be posted.
        AlarmReceiver.show(context);
        prefs.edit().putString("unlock_notice_day", today).apply();
    }
}
