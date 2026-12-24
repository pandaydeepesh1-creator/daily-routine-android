package com.daily.routine;
import android.content.*;
import java.text.SimpleDateFormat;
import java.util.*;

public class UnlockReceiver extends BroadcastReceiver {
 @Override public void onReceive(Context c,Intent i){
   if(!Intent.ACTION_USER_PRESENT.equals(i.getAction()))return;
   Calendar now=Calendar.getInstance();
   if(now.get(Calendar.HOUR_OF_DAY)<8)return;
   android.content.SharedPreferences p=c.getSharedPreferences("routine",0);
   String day=new SimpleDateFormat("yyyyMMdd",Locale.US).format(new Date());
   if(!day.equals(p.getString("day",""))){p.edit().clear().putString("day",day).apply();}
   if(p.getBoolean("task0",false)&&p.getBoolean("task1",false)&&p.getBoolean("task2",false))return;
   if(day.equals(p.getString("unlock_notice_day","")))return;
   p.edit().putString("unlock_notice_day",day).apply();
   AlarmReceiver.show(c);
 }
}
