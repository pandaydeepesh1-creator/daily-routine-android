package com.daily.routine;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/**
 * Single source of truth for the checklist's daily state and timing rules.
 * UI and broadcast receivers must use this class instead of resetting tasks
 * independently.
 */
public final class RoutineState {
    private RoutineState() {}

    public static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences("routine", Context.MODE_PRIVATE);
    }

    public static String todayKey() {
        return new SimpleDateFormat("yyyyMMdd", Locale.US).format(new Date());
    }

    public static synchronized void ensureToday(Context context) {
        SharedPreferences prefs = preferences(context);
        String today = todayKey();
        if (today.equals(prefs.getString("day", ""))) return;

        String raw = prefs.getString("tasks", "[]");
        try {
            JSONArray tasks = new JSONArray(raw);
            for (int i = 0; i < tasks.length(); i++) {
                JSONObject task = tasks.optJSONObject(i);
                if (task != null) task.put("done", false);
            }
            prefs.edit()
                .putString("tasks", tasks.toString())
                .putString("day", today)
                .putString("unlock_notice_day", "")
                .putLong("next_reminder_at", 0L)
                .putBoolean("reminder_pending_unlock", false)
                .apply();
        } catch (Exception ignored) {
            // Preserve the malformed payload for diagnosis; the UI's normal
            // task-initialization path can recover without a receiver race.
            prefs.edit()
                .putString("day", today)
                .putString("unlock_notice_day", "")
                .apply();
        }
    }

    public static JSONArray tasks(Context context) {
        try {
            return new JSONArray(preferences(context).getString("tasks", "[]"));
        } catch (Exception ignored) {
            return new JSONArray();
        }
    }

    public static boolean allDone(Context context) {
        JSONArray tasks = tasks(context);
        if (tasks.length() == 0) return true;
        for (int i = 0; i < tasks.length(); i++) {
            JSONObject task = tasks.optJSONObject(i);
            if (task != null && !task.optBoolean("done", false)) return false;
        }
        return true;
    }

    public static long nextReminderMillis(Context context) {
        return preferences(context).getLong("next_reminder_at", 0L);
    }

    public static void setNextReminderMillis(Context context, long whenMillis) {
        preferences(context).edit().putLong("next_reminder_at", whenMillis).apply();
    }

    public static int intervalMinutes(Context context) {
        return Math.max(5, Math.min(360,
            preferences(context).getInt("interval_minutes", 60)));
    }

    public static int activationMinutes(Context context) {
        SharedPreferences prefs = preferences(context);
        int hour = Math.max(0, Math.min(23, prefs.getInt("activation_hour", 8)));
        int minute = Math.max(0, Math.min(59, prefs.getInt("activation_minute", 0)));
        return hour * 60 + minute;
    }

    public static boolean activationReached(Context context) {
        Calendar now = Calendar.getInstance();
        int current = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
        return current >= activationMinutes(context);
    }

    public static long nextActivationMillis(Context context) {
        int minutes = activationMinutes(context);
        Calendar next = Calendar.getInstance();
        next.set(Calendar.HOUR_OF_DAY, minutes / 60);
        next.set(Calendar.MINUTE, minutes % 60);
        next.set(Calendar.SECOND, 0);
        next.set(Calendar.MILLISECOND, 0);
        if (next.getTimeInMillis() <= System.currentTimeMillis()) {
            next.add(Calendar.DAY_OF_YEAR, 1);
        }
        return next.getTimeInMillis();
    }
}
