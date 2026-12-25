package com.daily.routine;

import android.app.*;
import android.app.KeyguardManager;
import android.content.*;
import android.os.Build;
import android.content.pm.PackageManager;
import org.json.JSONArray;
import org.json.JSONObject;

public class AlarmReceiver extends BroadcastReceiver {
    private static final int ALARM_REQUEST = 1;
    private static final int END_REQUEST = 2;
    private static final int CYCLE_START_REQUEST = 3;
    private static final String CYCLE_START_ACTION = "com.daily.routine.CYCLE_START";

    static PendingIntent alarmPending(Context c) {
        Intent i = new Intent(c, AlarmReceiver.class);
        return PendingIntent.getBroadcast(c, ALARM_REQUEST, i,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    static PendingIntent cycleStartPending(Context c) {
        Intent i = new Intent(c, AlarmReceiver.class).setAction(CYCLE_START_ACTION);
        return PendingIntent.getBroadcast(c, CYCLE_START_REQUEST, i,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    static PendingIntent endPending(Context c) {
        Intent i = new Intent(c, AlarmReceiver.class).setAction("com.daily.routine.DAY_END");
        return PendingIntent.getBroadcast(c, END_REQUEST, i,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    static void scheduleDayEnd(Context c) {
        AlarmManager manager = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (manager == null) return;
        schedulePending(c, manager, endPending(c), RoutineState.nextDeadlineMillis(c));
    }

    private static void schedulePending(Context c, AlarmManager manager, PendingIntent pending, long at) {
        try {
            if (Build.VERSION.SDK_INT >= 23) {
                manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending);
            } else {
                manager.setExact(AlarmManager.RTC_WAKEUP, at, pending);
            }
        } catch (SecurityException deniedExactAlarmAccess) {
            // Android may deny exact alarms until the user grants special access.
            // The inexact allow-while-idle alarm still runs with the app closed.
            if (Build.VERSION.SDK_INT >= 23) {
                manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending);
            } else {
                manager.set(AlarmManager.RTC_WAKEUP, at, pending);
            }
        }
    }

    static void cancel(Context c) {
        AlarmManager manager = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (manager != null) manager.cancel(alarmPending(c));
        RoutineState.setNextReminderMillis(c, 0L);
        ReminderTimerService.stop(c);
    }

    static void schedule(Context c, long at) {
        AlarmManager manager = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (manager == null) return;
        schedulePending(c, manager, alarmPending(c), at);
    }

    static void cancelCycleStart(Context c) {
        AlarmManager manager = (AlarmManager)c.getSystemService(Context.ALARM_SERVICE);
        if (manager != null) manager.cancel(cycleStartPending(c));
    }

    static void nextMorning(Context c) {
        AlarmManager manager = (AlarmManager)c.getSystemService(Context.ALARM_SERVICE);
        if (manager == null) return;
        schedulePending(c, manager, cycleStartPending(c), RoutineState.nextActivationMillis(c));
    }

    static void resumeReminder(Context c) {
        if (RoutineState.afterDeadline(c) || RoutineState.allDone(c)) {
            cancel(c);
            nextMorning(c);
            return;
        }
        if (!RoutineState.activationReached(c)) {
            nextMorning(c);
            return;
        }
        if (RoutineState.completedActivities(c) == 0) {
            cancel(c);
            return;
        }

        long next = RoutineState.nextReminderMillis(c);
        if (next <= 0L) {
            // A reminder has already been delivered. Do not start another
            // countdown merely because the app was opened or the phone unlocked.
            // The user starts the next interval explicitly with "Remind me again".
            cancel(c);
            return;
        }
        long cutoff = RoutineState.nextDeadlineMillis(c);
        if (next > cutoff) next = cutoff;
        schedule(c, next);
    }

    static void scheduleNextReminder(Context c) {
        if (RoutineState.afterDeadline(c) || RoutineState.allDone(c)) {
            cancel(c);
            nextMorning(c);
        } else if (RoutineState.completedActivities(c) == 0) {
            cancel(c);
        } else if (RoutineState.activationReached(c)) {
            long existing = RoutineState.nextReminderMillis(c);
            if (existing > System.currentTimeMillis()) {
                schedule(c, Math.min(existing, RoutineState.nextDeadlineMillis(c)));
                return;
            }
            long next = System.currentTimeMillis() + RoutineState.intervalMinutes(c) * 60000L;
            long cutoff = RoutineState.nextDeadlineMillis(c);
            if (next > cutoff) next = cutoff;
            RoutineState.setNextReminderMillis(c, next);
            schedule(c, next);
        } else {
            nextMorning(c);
        }
    }

    private static void notifyPendingTemporaryTasks(Context c) {
        JSONArray tasks = RoutineState.temporaryTasks(c);
        int count = 0;
        for (int i = 0; i < tasks.length(); i++) {
            JSONObject task = tasks.optJSONObject(i);
            if (task != null && task.optBoolean("needs_decision", false)
                && !task.optBoolean("done", false)) count++;
        }
        if (count == 0) return;
        if (Build.VERSION.SDK_INT >= 33
            && c.checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) return;

        Intent open = new Intent(c, MainActivity.class)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent content = PendingIntent.getActivity(c, 2102, open,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder builder = Build.VERSION.SDK_INT >= 26
            ? new Notification.Builder(c, "routine_alarm")
            : new Notification.Builder(c);
        builder.setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Review unfinished temporary tasks")
            .setContentText(count == 1 ? "One task needs your decision." : count + " tasks need your decision.")
            .setStyle(new Notification.BigTextStyle().bigText(
                "Open Daily Routine to delete unfinished temporary tasks or schedule them for another date."))
            .setContentIntent(content)
            .setAutoCancel(true)
            .setPriority(Notification.PRIORITY_HIGH);
        NotificationManager manager = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager != null) {
            try { manager.notify(2102, builder.build()); } catch (SecurityException ignored) {}
        }
    }

    private static void postLockScreenReminder(Context c) {
        if (Build.VERSION.SDK_INT >= 33
            && c.checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) return;

        Intent open = new Intent(c, MainActivity.class)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra("show_reminder_overlay", true);
        PendingIntent content = PendingIntent.getActivity(c, 2101, open,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        NotificationManager manager = (NotificationManager)c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) return;
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = manager.getNotificationChannel("routine_alarm");
            if (channel == null) {
                channel = new NotificationChannel("routine_alarm", "Daily Routine reminders", NotificationManager.IMPORTANCE_HIGH);
                channel.setDescription("Lock-screen notifications for your daily checklist");
                channel.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
                manager.createNotificationChannel(channel);
            }
        }

        Notification.Builder builder = Build.VERSION.SDK_INT >= 26
            ? new Notification.Builder(c, "routine_alarm")
            : new Notification.Builder(c);
        builder.setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Your daily checklist is ready")
            .setContentText("Unlock your phone to see the full checklist.")
            .setCategory(Notification.CATEGORY_REMINDER)
            .setPriority(Notification.PRIORITY_HIGH)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setContentIntent(content)
            .setAutoCancel(true);
        try { manager.notify(2101, builder.build()); } catch (SecurityException ignored) {}
    }

    static boolean show(Context c) {
        RoutineState.ensureToday(c);
        RoutineState.processEndOfDay(c);
        if (RoutineState.afterDeadline(c) || !RoutineState.activationReached(c)
            || RoutineState.allDone(c)) {
            cancel(c);
            nextMorning(c);
            return false;
        }
        if (Build.VERSION.SDK_INT >= 23 && !android.provider.Settings.canDrawOverlays(c)) return false;
        // Do not consume the pending reminder until Android accepts the checklist launch.
        // If the launch is blocked, UnlockReceiver can try again on the next unlock.
        boolean launched = RoutineOverlayService.launch(c);
        if (!launched) return false;

        NotificationManager notifications = (NotificationManager)c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (notifications != null) notifications.cancel(2101);
        RoutineState.preferences(c).edit()
            .putString("unlock_notice_day", RoutineState.todayKey(c))
            .putBoolean("reminder_pending_unlock", false)
            .apply();
        return true;
    }

    @Override public void onReceive(Context c, Intent i) {
        if (i != null && "com.daily.routine.DAY_END".equals(i.getAction())) {
            // Finish the day that scheduled this alarm, even if Android
            // delivers it a little after midnight.
            String endingDay = RoutineState.preferences(c).getString("day", RoutineState.todayKey(c));
            RoutineState.finishDay(c, endingDay);
            if (endingDay.equals(RoutineState.todayKey(c))) {
                if (RoutineState.preferences(c).getBoolean("app_foreground", false)) {
                    c.sendBroadcast(new Intent("com.daily.routine.TEMPORARY_REVIEW").setPackage(c.getPackageName()));
                } else {
                    notifyPendingTemporaryTasks(c);
                }
            }
            c.stopService(new Intent(c, RoutineOverlayService.class));
            cancel(c);
            RoutineState.ensureToday(c);
            nextMorning(c);
            scheduleDayEnd(c);
            return;
        }

        RoutineState.ensureToday(c);
        RoutineState.processEndOfDay(c);
        boolean cycleStart = i != null && CYCLE_START_ACTION.equals(i.getAction());
        if (RoutineState.afterDeadline(c)) {
            c.stopService(new Intent(c, RoutineOverlayService.class));
            cancel(c);
            nextMorning(c);
            return;
        }
        if (RoutineState.allDone(c)) {
            cancel(c);
            nextMorning(c);
            return;
        }
        if (cycleStart) {
            KeyguardManager cycleKeyguard = (KeyguardManager)c.getSystemService(Context.KEYGUARD_SERVICE);
            if (cycleKeyguard != null && cycleKeyguard.isKeyguardLocked()) {
                RoutineState.preferences(c).edit().putBoolean("reminder_pending_unlock", true).apply();
                RoutineOverlayService.waitForUnlock(c);
                postLockScreenReminder(c);
            } else {
                show(c);
            }
            return;
        }
        if (RoutineState.completedActivities(c) == 0) {
            cancel(c);
            return;
        }

        // Coordinate with the active-screen timer so the same reminder is never shown twice.
        long scheduledAt = RoutineState.nextReminderMillis(c);
        long deliveredAt = RoutineState.preferences(c).getLong("reminder_delivery_at", 0L);
        long now = System.currentTimeMillis();
        if (scheduledAt <= 0L && deliveredAt > 0L && now - deliveredAt < 120000L) {
            return; // The foreground timer already displayed this reminder.
        }
        if (scheduledAt > 0L) {
            RoutineState.preferences(c).edit().putLong("reminder_delivery_at", scheduledAt).apply();
        }

        // The shared countdown has now expired. Clear it before showing or deferring the reminder.
        RoutineState.setNextReminderMillis(c, 0L);
        KeyguardManager keyguard = (KeyguardManager) c.getSystemService(Context.KEYGUARD_SERVICE);
        if (keyguard != null && keyguard.isKeyguardLocked()) {
            RoutineState.preferences(c).edit().putBoolean("reminder_pending_unlock", true).apply();
            RoutineOverlayService.waitForUnlock(c);
            postLockScreenReminder(c);
            return;
        }
        show(c);
    }
}
