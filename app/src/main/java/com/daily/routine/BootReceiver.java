package com.daily.routine;
import android.content.*;
import java.util.*;

public class BootReceiver extends BroadcastReceiver {
 @Override public void onReceive(Context c,Intent i){
   if(!Intent.ACTION_BOOT_COMPLETED.equals(i.getAction()))return;
   java.util.Calendar now=Calendar.getInstance();
   if(AlarmReceiver.activationReached(c.getSharedPreferences("routine",0)) && !AlarmReceiver.allDone(c.getSharedPreferences("routine",0)))AlarmReceiver.show(c);
   else AlarmReceiver.nextMorning(c);
 }
}