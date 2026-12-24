package com.daily.routine;
import android.content.*;
import java.text.SimpleDateFormat;
import java.util.*;

public class BootReceiver extends BroadcastReceiver {
 @Override public void onReceive(Context c,Intent i){
   if(!Intent.ACTION_BOOT_COMPLETED.equals(i.getAction()))return;
   android.content.SharedPreferences p=c.getSharedPreferences("routine",0);
   String day=new SimpleDateFormat("yyyyMMdd",Locale.US).format(new Date());
   if(!day.equals(p.getString("day",""))){p.edit().clear().putString("day",day).apply();p=c.getSharedPreferences("routine",0);}
   boolean done=p.getBoolean("task0",false)&&p.getBoolean("task1",false)&&p.getBoolean("task2",false);
   Calendar now=Calendar.getInstance();
   if(now.get(Calendar.HOUR_OF_DAY)>=8 && !done) AlarmReceiver.show(c);
   else AlarmReceiver.nextMorning(c);
 }
}
