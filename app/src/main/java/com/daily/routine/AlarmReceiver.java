package com.daily.routine;

import android.app.AlarmManager;
import android.app.BroadcastReceiver;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

public class AlarmReceiver extends android.content.BroadcastReceiver {
    private static final int ALARM_REQUEST = 1;
    private static final int NOTIFICATION_ID = 1001;
    private static final String CHANNEL_ID = "routine_alarm";

    static PendingIntent alarmPending(Context context) {
        Intent intent = new Intent(context, AlarmReceiver.class);
        return PendingIntent.getBroadcast(context, ALARM_REQUEST, intent,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    static void cancel(Context context) {
        AlarmManager manager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (manager != null) manager.cancel(alarmPending(context));
    }

    static void schedule(Context context, long whenMillis) {
        AlarmManager manager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (manager == null) return;
        PendingIntent pending = alarmPending(context);
        try {
            if (Build.VERSION.SDK_INT >= 23) {
                manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, whenMillis, pending);
            } else {
                manager.setExact(AlarmManager.RTC_WAKEUP, whenMillis, pending);
            }
        } catch (SecurityException denied) {
            // Inexact fallback: reminders still work, but Android may defer them.
            if (Build.VERSION.SDK_INT >= 23) {
                manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, whenMillis, pending);
            } else {
                manager.set(AlarmManager.RTC_WAKEUP, whenMillis, pending);
            }
        }
    }

    static void nextMorning(Context context) {
        schedule(context, RoutineState.nextActivationMillis(context));
    }

    static void scheduleNextReminder(Context context) {
        if (RoutineState.allDone(context)) {
            cancel(context);
            nextMorning(context);
        } else if (RoutineState.activationReached(context)) {
            schedule(context, System.currentTimeMillis()
                + RoutineState.intervalMinutes(context) * 60_000L);
        } else {
            nextMorning(context);
        }
    }

    static void show(Context context) {
        RoutineState.ensureToday(context);
        if (!RoutineState.activationReached(context) || RoutineState.allDone(context)) {
            nextMorning(context);
            return;
        }

        createChannel(context);
        Intent open = new Intent(context, MainActivity.class)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent fullScreen = PendingIntent.getActivity(context, 2, open,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification.Builder builder = Build.VERSION.SDK_INT >= 26
            ? new Notification.Builder(context, CHANNEL_ID)
            : new Notification.Builder(context);
        Notification notification = builder
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Daily Routine")
            .setContentText("Your checklist is waiting. Complete your remaining habits.")
            .setCategory(Notification.CATEGORY_ALARM)
            .setPriority(Notification.PRIORITY_MAX)
            .setFullScreenIntent(fullScreen, true)
            .setContentIntent(fullScreen)
            .setAutoCancel(true)
            .build();

        NotificationManager manager =
            (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager != null) manager.notify(NOTIFICATION_ID, notification);

        // Keep the reminder cycle alive until every task is checked.
        schedule(context, System.currentTimeMillis()
            + RoutineState.intervalMinutes(context) * 60_000L);
    }

    private static void createChannel(Context context) {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager manager =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            if (manager != null && manager.getNotificationChannel(CHANNEL_ID) == null) {
                NotificationChannel channel = new NotificationChannel(CHANNEL_ID,
                    "Daily Routine reminders", NotificationManager.IMPORTANCE_HIGH);
                channel.setDescription("Reminders for your daily checklist");
                channel.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
                manager.createNotificationChannel(channel);
            }
        }
    }

    @Override public void onReceive(Context context, Intent intent) {
        RoutineState.ensureToday(context);
        show(context);
    }
}
