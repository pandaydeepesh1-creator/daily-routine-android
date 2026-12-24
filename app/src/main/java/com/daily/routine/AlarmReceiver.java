package com.daily.routine;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

public class AlarmReceiver extends BroadcastReceiver {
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
        RoutineState.setNextReminderMillis(context, 0L);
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

    static void resumeReminder(Context context) {
        if (RoutineState.allDone(context)) {
            cancel(context);
            nextMorning(context);
            return;
        }
        if (!RoutineState.activationReached(context)) {
            nextMorning(context);
            return;
        }
        long next = RoutineState.nextReminderMillis(context);
        if (next <= 0L) {
            next = System.currentTimeMillis()
                + RoutineState.intervalMinutes(context) * 60_000L;
            RoutineState.setNextReminderMillis(context, next);
        }
        schedule(context, next);
    }

    static void scheduleNextReminder(Context context) {
        if (RoutineState.allDone(context)) {
            cancel(context);
            nextMorning(context);
        } else if (RoutineState.activationReached(context)) {
            long next = System.currentTimeMillis()
                + RoutineState.intervalMinutes(context) * 60_000L;
            RoutineState.setNextReminderMillis(context, next);
            schedule(context, next);
        } else {
            nextMorning(context);
        }
    }

    static boolean show(Context context) {
        RoutineState.ensureToday(context);
        if (!RoutineState.activationReached(context) || RoutineState.allDone(context)) {
            nextMorning(context);
            return false;
        }

        createChannel(context);
        NotificationManager manager =
            (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null || !manager.areNotificationsEnabled()) {
            scheduleNextReminder(context);
            return false;
        }

        Intent open = new Intent(context, MainActivity.class)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent content = PendingIntent.getActivity(context, 2, open,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification.Builder builder = Build.VERSION.SDK_INT >= 26
            ? new Notification.Builder(context, CHANNEL_ID)
            : new Notification.Builder(context);
        builder.setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Daily Routine")
            .setContentText("Your checklist is waiting. Complete your remaining habits.")
            .setCategory(Notification.CATEGORY_ALARM)
            .setPriority(Notification.PRIORITY_MAX)
            .setContentIntent(content)
            .setAutoCancel(true);

        boolean fullScreenAllowed = true;
        if (Build.VERSION.SDK_INT >= 34) {
            fullScreenAllowed = manager.canUseFullScreenIntent();
        }
        if (fullScreenAllowed) builder.setFullScreenIntent(content, true);

        manager.notify(NOTIFICATION_ID, builder.build());
        scheduleNextReminder(context);
        return true;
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
        if (RoutineState.allDone(context)) {
            cancel(context);
            nextMorning(context);
            return;
        }
        KeyguardManager keyguard =
            (KeyguardManager) context.getSystemService(Context.KEYGUARD_SERVICE);
        if (keyguard != null && keyguard.isKeyguardLocked()) {
            RoutineState.preferences(context).edit()
                .putBoolean("reminder_pending_unlock", true).apply();
            // Defer the visible reminder until the user next unlocks the phone.
            scheduleNextReminder(context);
            return;
        }
        show(context);
    }
}
