package com.daily.routine;

import android.app.*;
import android.content.*;
import android.os.*;
import android.app.KeyguardManager;
import android.os.PowerManager;

/**
 * Keeps a short-lived foreground countdown alive after the user snoozes a
 * reminder. AlarmManager remains scheduled as the backup delivery route.
 */
public class ReminderTimerService extends Service {
    private static final String CHANNEL = "routine_reminder_timer";
    private static final int NOTIFICATION_ID = 2103;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Runnable pendingTick;
    private long scheduledFor;

    public static void start(Context context) {
        long at = RoutineState.nextReminderMillis(context);
        if (at <= 0L) return;
        Intent intent = new Intent(context, ReminderTimerService.class);
        try {
            if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent);
            else context.startService(intent);
        } catch (RuntimeException ignored) {
            // The exact AlarmManager alarm remains armed as the backup.
        }
    }

    public static void stop(Context context) {
        context.stopService(new Intent(context, ReminderTimerService.class));
    }

    @Override public void onCreate() {
        super.onCreate();
        createChannel();
        Notification.Builder builder = Build.VERSION.SDK_INT >= 26
            ? new Notification.Builder(this, CHANNEL)
            : new Notification.Builder(this);
        Notification notification = builder
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Daily Routine reminder is active")
            .setContentText("Waiting for your next checklist reminder.")
            .setOngoing(true)
            .build();
        startForeground(NOTIFICATION_ID, notification);
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        scheduleFromSavedTime();
        return START_STICKY;
    }

    private void scheduleFromSavedTime() {
        if (pendingTick != null) handler.removeCallbacks(pendingTick);
        scheduledFor = RoutineState.nextReminderMillis(this);
        if (scheduledFor <= 0L || RoutineState.afterDeadline(this)
            || RoutineState.allDone(this) || RoutineState.completedActivities(this) == 0) {
            stopSelf();
            return;
        }
        long delay = Math.max(0L, scheduledFor - System.currentTimeMillis());
        pendingTick = this::onReminderTime;
        handler.postDelayed(pendingTick, delay);
    }

    private void onReminderTime() {
        long currentTarget = RoutineState.nextReminderMillis(this);
        if (currentTarget != scheduledFor || currentTarget <= 0L) {
            stopSelf();
            return;
        }
        long remaining = currentTarget - System.currentTimeMillis();
        if (remaining > 0L) {
            pendingTick = this::onReminderTime;
            handler.postDelayed(pendingTick, remaining);
            return;
        }
        if (RoutineState.afterDeadline(this) || RoutineState.allDone(this)
            || RoutineState.completedActivities(this) == 0) {
            stopSelf();
            return;
        }

        PowerManager power = (PowerManager)getSystemService(POWER_SERVICE);
        KeyguardManager keyguard = (KeyguardManager)getSystemService(KEYGUARD_SERVICE);
        boolean screenInteractive = power != null && power.isInteractive();
        boolean locked = keyguard != null && keyguard.isKeyguardLocked();

        // If the phone is asleep/locked, leave delivery to AlarmManager and
        // UnlockReceiver. This timer is the extra route for an active screen.
        if (!screenInteractive || locked) {
            stopSelf();
            return;
        }

        RoutineState.preferences(this).edit()
            .putLong("reminder_delivery_at", scheduledFor)
            .apply();
        RoutineState.setNextReminderMillis(this, 0L);
        AlarmReceiver.show(this);
        stopSelf();
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager manager = (NotificationManager)getSystemService(NOTIFICATION_SERVICE);
            if (manager != null && manager.getNotificationChannel(CHANNEL) == null) {
                manager.createNotificationChannel(new NotificationChannel(
                    CHANNEL, "Reminder timer", NotificationManager.IMPORTANCE_LOW));
            }
        }
    }

    @Override public void onDestroy() {
        if (pendingTick != null) handler.removeCallbacks(pendingTick);
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
