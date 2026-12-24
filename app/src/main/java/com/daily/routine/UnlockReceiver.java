package com.daily.routine;
import android.content.*;
import java.util.*;

public class UnlockReceiver extends BroadcastReceiver {
 @Override public void onReceive(Context c,Intent i){
   if(!Intent.ACTION_USER_PRESENT.equals(i.getAction()))return;
   SharedPreferences p=c.getSharedPreferences("routine",0);if(!AlarmReceiver.activationReached(p))return;
   Calendar now=Calendar.getInstance();
   String day=new java.text.SimpleDateFormat("yyyyMMdd",Locale.US).format(new Date());
   if(!day.equals(p.getString("day",""))){
     p.edit().putString("day",day).putString("unlock_notice_day","").apply();
     try{org.json.JSONArray a=new org.json.JSONArray(p.getString("tasks","[]"));for(int n=0;n<a.length();n++)a.getJSONObject(n).put("done",false);p.edit().putString("tasks",a.toString()).apply();}catch(Exception ignored){}
   }
   p=c.getSharedPreferences("routine",0);
   if(AlarmReceiver.allDone(p)||day.equals(p.getString("unlock_notice_day","")))return;
   p.edit().putString("unlock_notice_day",day).apply();AlarmReceiver.show(c);
 }
}