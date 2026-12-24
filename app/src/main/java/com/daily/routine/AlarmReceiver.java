package com.daily.routine;
import android.app.*;
import android.content.*;
import android.os.Build;

public class AlarmReceiver extends BroadcastReceiver {
 @Override public void onReceive(Context context,Intent intent){
   android.content.SharedPreferences p=context.getSharedPreferences("routine",0);
   boolean done=p.getBoolean("task0",false)&&p.getBoolean("task1",false)&&p.getBoolean("task2",false);
   if(done)return;
   Intent open=new Intent(context,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP);
   PendingIntent full=PendingIntent.getActivity(context,2,open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
   Notification.Builder b=Build.VERSION.SDK_INT>=26?new Notification.Builder(context,"routine_alarm"):new Notification.Builder(context);
   Notification n=b.setSmallIcon(android.R.drawable.ic_lock_idle_alarm).setContentTitle("Daily Routine").setContentText("Your checklist is waiting. Complete your three tasks.").setCategory(Notification.CATEGORY_ALARM).setPriority(Notification.PRIORITY_MAX).setFullScreenIntent(full,true).setContentIntent(full).setAutoCancel(true).build();
   ((NotificationManager)context.getSystemService(Context.NOTIFICATION_SERVICE)).notify(1001,n);
 }
}
