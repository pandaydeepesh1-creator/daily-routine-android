package com.daily.routine;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        if (!Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) return;

        RoutineState.ensureToday(context);
        RoutineState.processEndOfDay(context);
        AlarmReceiver.scheduleDayEnd(context);
        if (RoutineState.afterDeadline(context) || RoutineState.allDone(context)) {
            AlarmReceiver.cancel(context);
            AlarmReceiver.nextMorning(context);
        } else if (RoutineState.activationReached(context)) {
            // After reboot, resume the reminder cycle. The first-unlock
            // receiver separately handles a device that was locked at alarm time.
            AlarmReceiver.resumeReminder(context);
        } else {
            AlarmReceiver.nextMorning(context);
        }
    }
}
