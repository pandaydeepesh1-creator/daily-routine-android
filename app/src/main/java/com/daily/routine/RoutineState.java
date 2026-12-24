package com.daily.routine;
import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.util.UUID;
public final class RoutineState {
 private RoutineState(){}
 public static SharedPreferences preferences(Context c){return c.getSharedPreferences("routine",Context.MODE_PRIVATE);}
 public static String todayKey(){return new SimpleDateFormat("yyyyMMdd",Locale.US).format(new Date());}
 public static boolean afterNine(){return Calendar.getInstance().get(Calendar.HOUR_OF_DAY)>=21;}
 public static JSONArray tasks(Context c){SharedPreferences p=preferences(c);try{return new JSONArray(p.getString("permanent_tasks",p.getString("tasks","[]")));}catch(Exception e){return new JSONArray();}}
 public static JSONArray temporaryTasks(Context c){try{return new JSONArray(preferences(c).getString("temporary_tasks","[]"));}catch(Exception e){return new JSONArray();}}
 public static void saveTemporaryTasks(Context c,JSONArray a){preferences(c).edit().putString("temporary_tasks",a.toString()).apply();}
 public static void ensureToday(Context c){
  SharedPreferences p=preferences(c);String today=todayKey(),previous=p.getString("day","");
  if(!p.contains("permanent_tasks"))p.edit().putString("permanent_tasks",p.getString("tasks","[]")).apply();
  if(!previous.isEmpty()&&!previous.equals(today)){
   finishDay(c,previous);
   JSONArray temp=temporaryTasks(c),kept=new JSONArray();
   for(int i=0;i<temp.length();i++){JSONObject t=temp.optJSONObject(i);if(t==null)continue;String date=t.optString("date","");
    if(t.optBoolean("done",false)&&date.compareTo(today)<0)continue;
    if(!date.isEmpty()&&date.compareTo(today)<0&&!t.optBoolean("needs_decision",false))try{t.put("needs_decision",true);}catch(Exception ignored){}
    kept.put(t);
   }saveTemporaryTasks(c,kept);
   JSONArray habits=tasks(c);for(int i=0;i<habits.length();i++){JSONObject h=habits.optJSONObject(i);if(h!=null)try{h.put("done",false);}catch(Exception ignored){}}
   p.edit().putString("permanent_tasks",habits.toString()).apply();
  }
  if(!today.equals(previous))p.edit().putString("day",today).putString("unlock_notice_day","").putLong("next_reminder_at",0L).putBoolean("reminder_pending_unlock",false).apply();
 }
 public static void finishDay(Context c,String day){
  SharedPreferences p=preferences(c);if(p.getBoolean("day_end_processed_"+day,false))return;
  JSONArray habits=tasks(c),history;try{history=new JSONArray(p.getString("habit_history","[]"));}catch(Exception e){history=new JSONArray();}
  JSONObject record=new JSONObject();JSONArray entries=new JSONArray();
  try{record.put("date",day);for(int i=0;i<habits.length();i++){JSONObject h=habits.optJSONObject(i);if(h==null)continue;JSONObject item=new JSONObject();item.put("id",h.optString("id",UUID.randomUUID().toString()));item.put("text",h.optString("text","Habit"));item.put("status",h.optBoolean("done",false)?"completed":"missed");entries.put(item);}record.put("habits",entries);
   boolean replaced=false;for(int i=0;i<history.length();i++){JSONObject old=history.optJSONObject(i);if(old!=null&&day.equals(old.optString("date",""))){history.put(i,record);replaced=true;break;}}if(!replaced)history.put(record);
  }catch(Exception ignored){}
  JSONArray temp=temporaryTasks(c);for(int i=0;i<temp.length();i++){JSONObject t=temp.optJSONObject(i);if(t!=null&&day.equals(t.optString("date",""))&&!t.optBoolean("done",false))try{t.put("needs_decision",true);}catch(Exception ignored){}}
  p.edit().putString("habit_history",history.toString()).putBoolean("day_end_processed_"+day,true).apply();saveTemporaryTasks(c,temp);
 }
 public static void processEndOfDay(Context c){if(afterNine())finishDay(c,todayKey());}
 public static boolean allDone(Context c){JSONArray a=tasks(c);if(a.length()==0)return true;for(int i=0;i<a.length();i++){JSONObject h=a.optJSONObject(i);if(h!=null&&!h.optBoolean("done",false))return false;}return true;}
 public static int completedActivities(Context c){int count=0;JSONArray a=tasks(c);for(int i=0;i<a.length();i++){JSONObject h=a.optJSONObject(i);if(h!=null&&h.optBoolean("done",false))count++;}JSONArray temp=temporaryTasks(c);String today=todayKey();for(int i=0;i<temp.length();i++){JSONObject t=temp.optJSONObject(i);if(t!=null&&today.equals(t.optString("date",""))&&t.optBoolean("done",false))count++;}return count;}
 public static long nextReminderMillis(Context c){return preferences(c).getLong("next_reminder_at",0L);}
 public static void setNextReminderMillis(Context c,long t){preferences(c).edit().putLong("next_reminder_at",t).apply();}
 public static int intervalMinutes(Context c){return Math.max(5,Math.min(360,preferences(c).getInt("interval_minutes",60)));}
 public static int activationMinutes(Context c){SharedPreferences p=preferences(c);return Math.max(0,Math.min(23,p.getInt("activation_hour",8)))*60+Math.max(0,Math.min(59,p.getInt("activation_minute",0)));}
 public static boolean activationReached(Context c){Calendar n=Calendar.getInstance();return n.get(Calendar.HOUR_OF_DAY)*60+n.get(Calendar.MINUTE)>=activationMinutes(c);}
 public static long nextActivationMillis(Context c){int m=activationMinutes(c);Calendar n=Calendar.getInstance();n.set(Calendar.HOUR_OF_DAY,m/60);n.set(Calendar.MINUTE,m%60);n.set(Calendar.SECOND,0);n.set(Calendar.MILLISECOND,0);if(n.getTimeInMillis()<=System.currentTimeMillis())n.add(Calendar.DAY_OF_YEAR,1);return n.getTimeInMillis();}
 public static long nextNinePmMillis(){Calendar n=Calendar.getInstance();n.set(Calendar.HOUR_OF_DAY,21);n.set(Calendar.MINUTE,0);n.set(Calendar.SECOND,0);n.set(Calendar.MILLISECOND,0);if(n.getTimeInMillis()<=System.currentTimeMillis())n.add(Calendar.DAY_OF_YEAR,1);return n.getTimeInMillis();}
}