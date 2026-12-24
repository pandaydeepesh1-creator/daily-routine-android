package com.daily.routine;
import android.app.*;
import android.app.KeyguardManager;
import android.content.*;
import android.os.Build;
import java.util.Calendar;
public class AlarmReceiver extends BroadcastReceiver {
 private static final int ALARM_REQUEST=1,END_REQUEST=2;
 private static final String CHANNEL_ID="routine_alarm";
 static PendingIntent alarmPending(Context c){Intent i=new Intent(c,AlarmReceiver.class);return PendingIntent.getBroadcast(c,ALARM_REQUEST,i,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);}
 static PendingIntent endPending(Context c){Intent i=new Intent(c,AlarmReceiver.class).setAction("com.daily.routine.DAY_END");return PendingIntent.getBroadcast(c,END_REQUEST,i,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);}
 static void scheduleDayEnd(Context c){AlarmManager m=(AlarmManager)c.getSystemService(Context.ALARM_SERVICE);if(m==null)return;PendingIntent p=endPending(c);long at=RoutineState.nextNinePmMillis();try{if(Build.VERSION.SDK_INT>=23)m.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,at,p);else m.setExact(AlarmManager.RTC_WAKEUP,at,p);}catch(SecurityException e){m.set(AlarmManager.RTC_WAKEUP,at,p);}}
 static void cancel(Context c){AlarmManager m=(AlarmManager)c.getSystemService(Context.ALARM_SERVICE);if(m!=null)m.cancel(alarmPending(c));RoutineState.setNextReminderMillis(c,0L);}
 static void schedule(Context c,long at){AlarmManager m=(AlarmManager)c.getSystemService(Context.ALARM_SERVICE);if(m==null)return;PendingIntent p=alarmPending(c);try{if(Build.VERSION.SDK_INT>=23)m.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,at,p);else m.setExact(AlarmManager.RTC_WAKEUP,at,p);}catch(SecurityException e){m.set(AlarmManager.RTC_WAKEUP,at,p);}}
 static void nextMorning(Context c){schedule(c,RoutineState.nextActivationMillis(c));}
 private static long todayNinePm(){Calendar c=Calendar.getInstance();c.set(Calendar.HOUR_OF_DAY,21);c.set(Calendar.MINUTE,0);c.set(Calendar.SECOND,0);c.set(Calendar.MILLISECOND,0);return c.getTimeInMillis();}
 static void resumeReminder(Context c){if(RoutineState.afterNine()||RoutineState.allDone(c)){cancel(c);nextMorning(c);return;}if(!RoutineState.activationReached(c)){nextMorning(c);return;}long next=RoutineState.nextReminderMillis(c);if(next<=0L){next=System.currentTimeMillis()+RoutineState.intervalMinutes(c)*60000L;RoutineState.setNextReminderMillis(c,next);}if(next>=todayNinePm())next=todayNinePm();schedule(c,next);}
 static void scheduleNextReminder(Context c){if(RoutineState.afterNine()||RoutineState.allDone(c)){cancel(c);nextMorning(c);}else if(RoutineState.activationReached(c)){long next=System.currentTimeMillis()+RoutineState.intervalMinutes(c)*60000L;long cutoff=todayNinePm();if(next>cutoff)next=cutoff;RoutineState.setNextReminderMillis(c,next);schedule(c,next);}else nextMorning(c);}
 static boolean show(Context c){RoutineState.ensureToday(c);RoutineState.processEndOfDay(c);if(RoutineState.afterNine()||!RoutineState.activationReached(c)||RoutineState.allDone(c)){cancel(c);nextMorning(c);return false;}if(Build.VERSION.SDK_INT>=23&&!android.provider.Settings.canDrawOverlays(c))return false;RoutineOverlayService.launch(c);RoutineState.preferences(c).edit().putString("unlock_notice_day",RoutineState.todayKey()).putBoolean("reminder_pending_unlock",false).apply();return true;}
 @Override public void onReceive(Context c,Intent i){RoutineState.ensureToday(c);if(i!=null&&"com.daily.routine.DAY_END".equals(i.getAction())){RoutineState.finishDay(c,RoutineState.todayKey());cancel(c);nextMorning(c);scheduleDayEnd(c);return;}RoutineState.processEndOfDay(c);if(RoutineState.afterNine()){cancel(c);nextMorning(c);return;}if(RoutineState.allDone(c)){cancel(c);nextMorning(c);return;}KeyguardManager k=(KeyguardManager)c.getSystemService(Context.KEYGUARD_SERVICE);if(k!=null&&k.isKeyguardLocked()){RoutineState.preferences(c).edit().putBoolean("reminder_pending_unlock",true).apply();return;}show(c);}
}