package com.daily.routine;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.graphics.Typeface;
import android.view.*;
import android.widget.*;
import java.text.SimpleDateFormat;
import java.util.*;

public class MainActivity extends Activity {
    static final String[] TASKS={"Drink vinegar water","Take my medicine before meal","Go for a walk"};
    android.content.SharedPreferences prefs;
    LinearLayout list;
    TextView status;
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON|WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED|WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        prefs=getSharedPreferences("routine",0); ensureToday(); buildUi(); createChannel();
        if(Build.VERSION.SDK_INT>=33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS")!=android.content.pm.PackageManager.PERMISSION_GRANTED) requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"},10);
        if(allDone()) scheduleNextMorning(); else scheduleHourly();
    }
    void ensureToday(){
        String today=new SimpleDateFormat("yyyyMMdd",Locale.US).format(new Date());
        if(!today.equals(prefs.getString("day",""))){ prefs.edit().clear().putString("day",today).apply(); }
    }
    void buildUi(){
        LinearLayout root=new LinearLayout(this); root.setOrientation(1); root.setPadding(28,42,28,24); root.setGravity(Gravity.CENTER_HORIZONTAL); root.setBackgroundColor(0xFFF5F7FA);
        TextView title=new TextView(this); title.setText("Daily Routine"); title.setTextSize(30); title.setTypeface(null,Typeface.BOLD); title.setTextColor(0xFF172033); root.addView(title);
        TextView sub=new TextView(this); sub.setText("Complete all three tasks to finish your day."); sub.setTextSize(15); sub.setTextColor(0xFF596579); sub.setPadding(0,8,0,28); root.addView(sub);
        list=new LinearLayout(this); list.setOrientation(1); root.addView(list,new LinearLayout.LayoutParams(-1,0,1));
        status=new TextView(this); status.setTextSize(15); status.setTextColor(0xFF246B48); status.setPadding(0,16,0,14); root.addView(status);
        Button snooze=new Button(this); snooze.setText("Remind me again in 1 hour"); snooze.setOnClickListener(v->{scheduleHourly(); finish();}); root.addView(snooze,new LinearLayout.LayoutParams(-1,-2));
        setContentView(root); refresh();
    }
    void refresh(){
        list.removeAllViews(); int done=0;
        for(int i=0;i<TASKS.length;i++){
            final int n=i; boolean checked=prefs.getBoolean("task"+i,false); if(checked)done++;
            CheckBox cb=new CheckBox(this); cb.setText(TASKS[i]); cb.setTextSize(18); cb.setPadding(8,22,8,22); cb.setTextColor(0xFF172033); cb.setChecked(checked);
            cb.setOnCheckedChangeListener((v,is)->{prefs.edit().putBoolean("task"+n,is).apply(); refresh(); if(allDone()){cancelAlarm(); scheduleNextMorning(); status.setText("All done. Enjoy the rest of your day!");} else scheduleHourly();});
            list.addView(cb);
            View line=new View(this); line.setBackgroundColor(0xFFE1E6ED); list.addView(line,new LinearLayout.LayoutParams(-1,1));
        }
        status.setText(done==3?"All done. Enjoy the rest of your day!":done+" of 3 tasks completed");
    }
    boolean allDone(){return prefs.getBoolean("task0",false)&&prefs.getBoolean("task1",false)&&prefs.getBoolean("task2",false);}
    void createChannel(){
        if(Build.VERSION.SDK_INT>=26){NotificationChannel c=new NotificationChannel("routine_alarm","Daily Routine reminders",NotificationManager.IMPORTANCE_HIGH); c.setDescription("Full-screen reminders for your daily checklist"); c.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC); ((NotificationManager)getSystemService(NOTIFICATION_SERVICE)).createNotificationChannel(c);}
    }
    PendingIntent alarmPending(){Intent i=new Intent(this,AlarmReceiver.class); return PendingIntent.getBroadcast(this,1,i,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);}
    void setAlarm(long when){
        AlarmManager am=(AlarmManager)getSystemService(ALARM_SERVICE);
        if(Build.VERSION.SDK_INT>=31 && !am.canScheduleExactAlarms()){
            try{startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:"+getPackageName())));}catch(Exception ignored){}
        }
        try{if(Build.VERSION.SDK_INT>=23)am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,when,alarmPending());else am.setExact(AlarmManager.RTC_WAKEUP,when,alarmPending());}
        catch(SecurityException e){am.set(AlarmManager.RTC_WAKEUP,when,alarmPending());}
    }
    void scheduleHourly(){if(!allDone())setAlarm(System.currentTimeMillis()+60*60*1000L);}
    void scheduleNextMorning(){
        Calendar c=Calendar.getInstance(); c.set(Calendar.HOUR_OF_DAY,8);c.set(Calendar.MINUTE,0);c.set(Calendar.SECOND,0);c.set(Calendar.MILLISECOND,0);if(c.getTimeInMillis()<=System.currentTimeMillis())c.add(Calendar.DAY_OF_YEAR,1);setAlarm(c.getTimeInMillis());
    }
    void cancelAlarm(){((AlarmManager)getSystemService(ALARM_SERVICE)).cancel(alarmPending());}
}
