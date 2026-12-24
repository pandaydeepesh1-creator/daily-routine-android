package com.daily.routine;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.util.UUID;

public final class RoutineState {
    private RoutineState() {}

    public static SharedPreferences preferences(Context c) {
        return c.getSharedPreferences("routine", Context.MODE_PRIVATE);
    }

    // A routine day belongs to the morning on which its 8 AM cycle starts.
    // Between midnight and morning activation, it still belongs to yesterday's cycle.
    public static String todayKey(Context c) {
        Calendar cycle = Calendar.getInstance();
        int nowMinutes = cycle.get(Calendar.HOUR_OF_DAY) * 60 + cycle.get(Calendar.MINUTE);
        if (nowMinutes < activationMinutes(c)) cycle.add(Calendar.DAY_OF_YEAR, -1);
        return new SimpleDateFormat("yyyyMMdd", Locale.US).format(cycle.getTime());
    }

    // Compatibility overload for legacy callers; app components should pass Context.
    public static String todayKey() {
        return new SimpleDateFormat("yyyyMMdd", Locale.US).format(new Date());
    }

    public static int deadlineHour(Context c) {
        return Math.max(0, Math.min(23, preferences(c).getInt("deadline_hour", 22)));
    }

    public static int deadlineMinute(Context c) {
        return Math.max(0, Math.min(59, preferences(c).getInt("deadline_minute", 0)));
    }

    // Midnight is treated as the end of the selected day (23:59:59), not
    // the beginning of that day.
    public static long deadlineMillisForToday(Context c) {
        Calendar end = Calendar.getInstance();
        end.set(Calendar.HOUR_OF_DAY, deadlineHour(c));
        end.set(Calendar.MINUTE, deadlineMinute(c));
        end.set(Calendar.SECOND, 0);
        end.set(Calendar.MILLISECOND, 0);
        if (deadlineHour(c) == 0 && deadlineMinute(c) == 0) {
            end.set(Calendar.HOUR_OF_DAY, 23);
            end.set(Calendar.MINUTE, 59);
            end.set(Calendar.SECOND, 59);
        }
        return end.getTimeInMillis();
    }

    public static long nextDeadlineMillis(Context c) {
        Calendar end = Calendar.getInstance();
        end.set(Calendar.HOUR_OF_DAY, deadlineHour(c));
        end.set(Calendar.MINUTE, deadlineMinute(c));
        end.set(Calendar.SECOND, 0);
        end.set(Calendar.MILLISECOND, 0);
        if (deadlineHour(c) == 0 && deadlineMinute(c) == 0) {
            end.set(Calendar.HOUR_OF_DAY, 23);
            end.set(Calendar.MINUTE, 59);
            end.set(Calendar.SECOND, 59);
        }
        if (end.getTimeInMillis() <= System.currentTimeMillis()) {
            end.add(Calendar.DAY_OF_YEAR, 1);
        }
        return end.getTimeInMillis();
    }

    // True whenever the current clock time is outside today's active routine
    // window: before morning activation or at/after the daily reminder deadline.
    public static boolean afterDeadline(Context c) {
        return pastDeadlineTime(c) || !activationReached(c);
    }

    // This checks only the configured end time. Keep it separate from
    // afterDeadline(), because the pre-activation overnight period belongs
    // to the next morning and must not prematurely finish that new day.
    public static boolean pastDeadlineTime(Context c) {
        return System.currentTimeMillis() >= deadlineMillisForToday(c);
    }

    // Kept as a compatibility alias for existing app components.
    public static boolean afterNine() {
        return afterDeadlineFromPreferences();
    }

    private static boolean afterDeadlineFromPreferences() {
        SharedPreferences p = null;
        // Existing callers are updated to use afterDeadline(Context).
        // This fallback preserves the historical 9 PM behaviour if called
        // by any older component that has not yet been migrated.
        Calendar now = Calendar.getInstance();
        int hour = 21;
        int minute = 0;
        return now.get(Calendar.HOUR_OF_DAY) > hour
            || (now.get(Calendar.HOUR_OF_DAY) == hour && now.get(Calendar.MINUTE) >= minute);
    }

    public static JSONArray tasks(Context c) {
        SharedPreferences p = preferences(c);
        try {
            return new JSONArray(p.getString("permanent_tasks", p.getString("tasks", "[]")));
        } catch (Exception e) {
            return new JSONArray();
        }
    }

    public static JSONArray temporaryTasks(Context c) {
        try {
            return new JSONArray(preferences(c).getString("temporary_tasks", "[]"));
        } catch (Exception e) {
            return new JSONArray();
        }
    }

    public static void saveTemporaryTasks(Context c, JSONArray a) {
        preferences(c).edit().putString("temporary_tasks", a.toString()).apply();
    }

    public static void ensureToday(Context c) {
        SharedPreferences p = preferences(c);
        String today = todayKey(c);
        String previous = p.getString("day", "");

        if (!p.contains("permanent_tasks")) {
            p.edit().putString("permanent_tasks", p.getString("tasks", "[]")).apply();
        }

        if (!previous.isEmpty() && !previous.equals(today)) {
            // Finalize the previous cycle only if that cycle actually reached
            // its morning activation. This avoids inventing a missed day when
            // the app is first installed during the overnight inactive period.
            if (previous.equals(p.getString("cycle_started_day", ""))) {
                finishDay(c, previous);
            }

            JSONArray temp = temporaryTasks(c);
            JSONArray kept = new JSONArray();
            for (int i = 0; i < temp.length(); i++) {
                JSONObject t = temp.optJSONObject(i);
                if (t == null) continue;
                String date = t.optString("date", "");
                if (!date.isEmpty() && date.compareTo(today) < 0) {
                    // Completed one-time tasks and tasks left undecided at the
                    // previous cutoff are removed from the active task list.
                    if (t.optBoolean("done", false) || t.optBoolean("needs_decision", false)) continue;
                    try { t.put("needs_decision", true); } catch (Exception ignored) {}
                }
                kept.put(t);
            }
            saveTemporaryTasks(c, kept);

            JSONArray habits = tasks(c);
            for (int i = 0; i < habits.length(); i++) {
                JSONObject h = habits.optJSONObject(i);
                if (h != null) {
                    try { h.put("done", false); } catch (Exception ignored) {}
                }
            }
            p.edit().putString("permanent_tasks", habits.toString()).apply();
        }

        if (!today.equals(previous)) {
            p.edit()
                .putString("day", today)
                .putString("unlock_notice_day", "")
                .putLong("next_reminder_at", 0L)
                .putBoolean("reminder_pending_unlock", false)
                .apply();
        }

        // Mark a cycle as started only during its active window.
        if (activationReached(c) && !pastDeadlineTime(c)) {
            p.edit().putString("cycle_started_day", today).apply();
        }
    }

    public static void finishDay(Context c, String day) {
        SharedPreferences p = preferences(c);
        if (p.getBoolean("day_end_processed_" + day, false)) return;

        JSONArray habits = tasks(c);
        JSONArray history;
        try { history = new JSONArray(p.getString("habit_history", "[]")); }
        catch (Exception e) { history = new JSONArray(); }

        JSONObject record = new JSONObject();
        JSONArray entries = new JSONArray();
        try {
            record.put("date", day);
            for (int i = 0; i < habits.length(); i++) {
                JSONObject h = habits.optJSONObject(i);
                if (h == null) continue;
                JSONObject item = new JSONObject();
                item.put("id", h.optString("id", UUID.randomUUID().toString()));
                item.put("text", h.optString("text", "Habit"));
                item.put("kind", "permanent");
                item.put("status", h.optBoolean("done", false) ? "completed" : "missed");
                entries.put(item);
            }

            JSONArray temporary = temporaryTasks(c);
            for (int i = 0; i < temporary.length(); i++) {
                JSONObject task = temporary.optJSONObject(i);
                if (task == null || !day.equals(task.optString("date", ""))) continue;
                JSONObject item = new JSONObject();
                item.put("id", task.optString("id", UUID.randomUUID().toString()));
                item.put("text", task.optString("text", "Temporary task"));
                item.put("kind", "temporary");
                item.put("status", task.optBoolean("done", false) ? "completed" : "missed");
                entries.put(item);
            }
            record.put("habits", entries);
            boolean replaced = false;
            for (int i = 0; i < history.length(); i++) {
                JSONObject old = history.optJSONObject(i);
                if (old != null && day.equals(old.optString("date", ""))) {
                    history.put(i, record);
                    replaced = true;
                    break;
                }
            }
            if (!replaced) history.put(record);
        } catch (Exception ignored) {}

        JSONArray temp = temporaryTasks(c);
        for (int i = 0; i < temp.length(); i++) {
            JSONObject t = temp.optJSONObject(i);
            if (t != null && day.equals(t.optString("date", "")) && !t.optBoolean("done", false)) {
                try { t.put("needs_decision", true); } catch (Exception ignored) {}
            }
        }

        p.edit()
            .putString("habit_history", history.toString())
            .putBoolean("day_end_processed_" + day, true)
            .apply();
        saveTemporaryTasks(c, temp);
    }

    public static void processEndOfDay(Context c) {
        if (pastDeadlineTime(c)) finishDay(c, todayKey(c));
    }

    public static boolean allDone(Context c) {
        int total = 0;
        JSONArray permanent = tasks(c);
        for (int i = 0; i < permanent.length(); i++) {
            JSONObject h = permanent.optJSONObject(i);
            if (h == null) continue;
            total++;
            if (!h.optBoolean("done", false)) return false;
        }
        JSONArray temporary = temporaryTasks(c);
        String today = todayKey(c);
        for (int i = 0; i < temporary.length(); i++) {
            JSONObject t = temporary.optJSONObject(i);
            if (t == null || !today.equals(t.optString("date", ""))) continue;
            total++;
            if (!t.optBoolean("done", false)) return false;
        }
        return total > 0;
    }

    public static int completedActivities(Context c) {
        int count = 0;
        JSONArray a = tasks(c);
        for (int i = 0; i < a.length(); i++) {
            JSONObject h = a.optJSONObject(i);
            if (h != null && h.optBoolean("done", false)) count++;
        }
        JSONArray temp = temporaryTasks(c);
        String today = todayKey();
        for (int i = 0; i < temp.length(); i++) {
            JSONObject t = temp.optJSONObject(i);
            if (t != null && today.equals(t.optString("date", "")) && t.optBoolean("done", false)) count++;
        }
        return count;
    }

    public static long nextReminderMillis(Context c) {
        return preferences(c).getLong("next_reminder_at", 0L);
    }

    public static void setNextReminderMillis(Context c, long t) {
        preferences(c).edit().putLong("next_reminder_at", t).apply();
    }

    public static int intervalMinutes(Context c) {
        return Math.max(5, Math.min(360, preferences(c).getInt("interval_minutes", 60)));
    }

    public static int activationMinutes(Context c) {
        SharedPreferences p = preferences(c);
        return Math.max(0, Math.min(23, p.getInt("activation_hour", 8))) * 60
            + Math.max(0, Math.min(59, p.getInt("activation_minute", 0)));
    }

    public static boolean activationReached(Context c) {
        Calendar n = Calendar.getInstance();
        return n.get(Calendar.HOUR_OF_DAY) * 60 + n.get(Calendar.MINUTE) >= activationMinutes(c);
    }

    public static long nextActivationMillis(Context c) {
        int m = activationMinutes(c);
        Calendar n = Calendar.getInstance();
        n.set(Calendar.HOUR_OF_DAY, m / 60);
        n.set(Calendar.MINUTE, m % 60);
        n.set(Calendar.SECOND, 0);
        n.set(Calendar.MILLISECOND, 0);
        if (n.getTimeInMillis() <= System.currentTimeMillis()) n.add(Calendar.DAY_OF_YEAR, 1);
        return n.getTimeInMillis();
    }
}
