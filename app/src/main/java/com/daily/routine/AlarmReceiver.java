package com.daily.routine;
import android.app.*;
import android.content.*;
import android.os.Build;
import org.json.*;

public class AlarmReceiver extends BroadcastReceiver {
 static JSONArray tasks(SharedPreferences p){try{return new JSONArray(p.getString("tasks","[]"));}catch(Exception e){return new JSONArray();}}
 static boolean allDone(SharedPreferences p){JSONArray a=tasks(p);if(a.length()==0)return true;for(int i=0;i<a.length();i++)if(!a.optJSONObject(i).optBoolean("done",false))return false;return true;}
 static int interval(SharedPreferences p){return Math.max(5,p.getInt("interval_minutes",60));}
 static void schedule(Context c,long when){Intent i=new Intent(c,AlarmReceiver.class);PendingIntent pi=PendingIntent.getBroadcast(c,1,i,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);AlarmManager am=(AlarmManager)c.getSystemService(Context.ALARM_SERVICE);try{if(Build.VERSION.SDK_INT>=23)am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,when,pi);else am.setExact(AlarmManager.RTC_WAKEUP,when,pi);}catch(SecurityException e){am.set(AlarmManager.RTC_WAKEUP,when,pi);}}
 static int activationMinutes(SharedPreferences p){int h=Math.max(0,Math.min(23,p.getInt("activation_hour",8)));int m=Math.max(0,Math.min(59,p.getInt("activation_minute",0)));return h*60+m;}
 static boolean activationReached(SharedPreferences p){java.util.Calendar n=java.util.Calendar.getInstance();return n.get(java.util.Calendar.HOUR_OF_DAY)*60+n.get(java.util.Calendar.MINUTE)>=activationMinutes(p);}
 static void nextMorning(Context c){SharedPreferences p=c.getSharedPreferences("routine",0);java.util.Calendar cal=java.util.Calendar.getInstance();int mins=activationMinutes(p);cal.set(java.util.Calendar.HOUR_OF_DAY,mins/60);cal.set(java.util.Calendar.MINUTE,mins%60);cal.set(java.util.Calendar.SECOND,0);cal.set(java.util.Calendar.MILLISECOND,0);if(cal.getTimeInMillis()<=System.currentTimeMillis())cal.add(java.util.Calendar.DAY_OF_YEAR,1);schedule(c,cal.getTimeInMillis());}
 static void show(Context c){
   SharedPreferences p=c.getSharedPreferences("routine",0);
   String today=new java.text.SimpleDateFormat("yyyyMMdd",java.util.Locale.US).format(new java.util.Date());
   if(!today.equals(p.getString("day",""))){
     p.edit().putString("day",today).putString("unlock_notice_day","").apply();
     try { JSONArray a=tasks(p); for(int i=0;i<a.length();i++)a.getJSONObject(i).put("done",false); p.edit().putString("tasks",a.toString()).apply(); } catch(Exception ignored) {}
     p=c.getSharedPreferences("routine",0);
   }
   if(allDone(p)||!activationReached(p)){nextMorning(c);return;}
   Intent open=new Intent(c,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP);
   PendingIntent full=PendingIntent.getActivity(c,2,open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
   if(Build.VERSION.SDK_INT>=26){NotificationChannel ch=new NotificationChannel("routine_alarm","Daily Routine reminders",NotificationManager.IMPORTANCE_HIGH);ch.setDescription("Reminders for your daily checklist");ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);((NotificationManager)c.getSystemService(Context.NOTIFICATION_SERVICE)).createNotificationChannel(ch);}
   Notification.Builder b=Build.VERSION.SDK_INT>=26?new Notification.Builder(c,"routine_alarm"):new Notification.Builder(c);
   Notification n=b.setSmallIcon(android.R.drawable.ic_lock_idle_alarm).setContentTitle("Daily Routine").setContentText("Your checklist is waiting. Complete your remaining tasks.").setCategory(Notification.CATEGORY_ALARM).setPriority(Notification.PRIORITY_MAX).setFullScreenIntent(full,true).setContentIntent(full).setAutoCancel(true).build();
   ((NotificationManager)c.getSystemService(Context.NOTIFICATION_SERVICE)).notify(1001,n);
   schedule(c,System.currentTimeMillis()+interval(p)*60*1000L);
 }
 @Override public void onReceive(Context context,Intent intent){show(context);}
}