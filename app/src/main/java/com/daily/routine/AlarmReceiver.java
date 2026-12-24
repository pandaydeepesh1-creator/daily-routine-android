package com.daily.routine;
import android.app.*;
import android.content.*;
import android.os.Build;
import java.text.SimpleDateFormat;
import java.util.*;

public class AlarmReceiver extends BroadcastReceiver {
 static String today(){return new SimpleDateFormat("yyyyMMdd",Locale.US).format(new Date());}
 static boolean allDone(SharedPreferences p){return p.getBoolean("task0",false)&&p.getBoolean("task1",false)&&p.getBoolean("task2",false);}
 static void schedule(Context c,long when){
   Intent i=new Intent(c,AlarmReceiver.class);
   PendingIntent pi=PendingIntent.getBroadcast(c,1,i,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
   AlarmManager am=(AlarmManager)c.getSystemService(Context.ALARM_SERVICE);
   try{if(Build.VERSION.SDK_INT>=23)am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,when,pi);else am.setExact(AlarmManager.RTC_WAKEUP,when,pi);}
   catch(SecurityException e){am.set(AlarmManager.RTC_WAKEUP,when,pi);}
 }
 static void nextMorning(Context c){
   Calendar cal=Calendar.getInstance();cal.set(Calendar.HOUR_OF_DAY,8);cal.set(Calendar.MINUTE,0);cal.set(Calendar.SECOND,0);cal.set(Calendar.MILLISECOND,0);
   if(cal.getTimeInMillis()<=System.currentTimeMillis())cal.add(Calendar.DAY_OF_YEAR,1);
   schedule(c,cal.getTimeInMillis());
 }
 static void show(Context c){
   SharedPreferences p=c.getSharedPreferences("routine",0);
   if(!today().equals(p.getString("day",""))){p.edit().clear().putString("day",today()).apply();p=c.getSharedPreferences("routine",0);}
   if(allDone(p)){nextMorning(c);return;}
   Intent open=new Intent(c,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP);
   PendingIntent full=PendingIntent.getActivity(c,2,open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
   if(Build.VERSION.SDK_INT>=26){
     NotificationChannel ch=new NotificationChannel("routine_alarm","Daily Routine reminders",NotificationManager.IMPORTANCE_HIGH);
     ch.setDescription("Full-screen reminders for your daily checklist");ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
     ((NotificationManager)c.getSystemService(Context.NOTIFICATION_SERVICE)).createNotificationChannel(ch);
   }
   Notification.Builder b=Build.VERSION.SDK_INT>=26?new Notification.Builder(c,"routine_alarm"):new Notification.Builder(c);
   Notification n=b.setSmallIcon(android.R.drawable.ic_lock_idle_alarm).setContentTitle("Daily Routine").setContentText("Your checklist is waiting. Complete your three tasks.").setCategory(Notification.CATEGORY_ALARM).setPriority(Notification.PRIORITY_MAX).setFullScreenIntent(full,true).setContentIntent(full).setAutoCancel(true).build();
   ((NotificationManager)c.getSystemService(Context.NOTIFICATION_SERVICE)).notify(1001,n);
   schedule(c,System.currentTimeMillis()+60*60*1000L);
 }
 @Override public void onReceive(Context context,Intent intent){show(context);}
}
