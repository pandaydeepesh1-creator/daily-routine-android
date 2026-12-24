package com.daily.routine;
import android.content.*;
import java.util.*;

public class BootReceiver extends BroadcastReceiver {
 @Override public void onReceive(Context c,Intent i){
   if(!Intent.ACTION_BOOT_COMPLETED.equals(i.getAction()))return;
   Calendar cal=Calendar.getInstance();cal.set(Calendar.HOUR_OF_DAY,8);cal.set(Calendar.MINUTE,0);cal.set(Calendar.SECOND,0);cal.set(Calendar.MILLISECOND,0);
   if(cal.getTimeInMillis()<=System.currentTimeMillis())cal.add(Calendar.DAY_OF_YEAR,1);
   AlarmReceiver.schedule(c,cal.getTimeInMillis());
 }
}
