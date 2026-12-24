package com.daily.routine;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.text.SimpleDateFormat;
import java.util.*;

public class MainActivity extends Activity {
    SharedPreferences prefs;
    LinearLayout root, list;
    TextView status, progress, intervalLabel;
    Spinner intervalSpinner;
    int[] intervals={25,45,60,90,120,-1};
    String[] intervalNames={"25 minutes","45 minutes","1 hour","1 hour 30 minutes","2 hours","Custom…"};
    int theme=0;
    int[][] palettes={{0xFF102A43,0xFF2C5364,0xFFF3F7FB},{0xFF42275A,0xFF734B6D,0xFFFFF7FB},{0xFF134E5E,0xFF71B280,0xFFF3FBF6},{0xFF614385,0xFF516395,0xFFF7F5FF}};
    String[] themeNames={"Ocean","Plum","Forest","Lavender"};

    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON|WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED|WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        prefs=getSharedPreferences("routine",0);
        ensureToday(); ensureTasks(); createChannel(); buildUi();
        if(Build.VERSION.SDK_INT>=33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS")!=android.content.pm.PackageManager.PERMISSION_GRANTED) requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"},10);
        if(allDone()) AlarmReceiver.nextMorning(this); else scheduleNext();
    }

    void ensureToday(){
        String today=new SimpleDateFormat("yyyyMMdd",Locale.US).format(new Date());
        if(!today.equals(prefs.getString("day",""))){
            prefs.edit().putString("day",today).putString("unlock_notice_day","").apply();
            String raw=prefs.getString("tasks","");
            try { JSONArray a=new JSONArray(raw); for(int i=0;i<a.length();i++)a.getJSONObject(i).put("done",false); prefs.edit().putString("tasks",a.toString()).apply(); }
            catch(Exception e){prefs.edit().remove("tasks").apply();}
        }
        prefs.edit().putString("day",today).apply();
    }
    void ensureTasks(){
        if(prefs.getString("tasks","").isEmpty()){
            JSONArray a=new JSONArray();
            addJsonTask(a,"Drink vinegar water",false); addJsonTask(a,"Take my medicine before meal",false); addJsonTask(a,"Go for a walk",false);
            prefs.edit().putString("tasks",a.toString()).apply();
        }
    }
    void addJsonTask(JSONArray a,String name,boolean done){JSONObject o=new JSONObject();try{o.put("id",UUID.randomUUID().toString());o.put("text",name);o.put("done",done);a.put(o);}catch(Exception ignored){}}
    JSONArray tasks(){try{return new JSONArray(prefs.getString("tasks","[]"));}catch(Exception e){return new JSONArray();}}
    void saveTasks(JSONArray a){prefs.edit().putString("tasks",a.toString()).apply();}
    boolean allDone(){JSONArray a=tasks();if(a.length()==0)return true;for(int i=0;i<a.length();i++)if(!a.optJSONObject(i).optBoolean("done",false))return false;return true;}
    int completed(){JSONArray a=tasks();int n=0;for(int i=0;i<a.length();i++)if(a.optJSONObject(i).optBoolean("done",false))n++;return n;}
    int interval(){return prefs.getInt("interval_minutes",60);}
    void scheduleNext(){if(!allDone())setAlarm(System.currentTimeMillis()+interval()*60*1000L);}
    PendingIntent alarmPending(){Intent i=new Intent(this,AlarmReceiver.class);return PendingIntent.getBroadcast(this,1,i,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);}
    void setAlarm(long when){
        AlarmManager am=(AlarmManager)getSystemService(ALARM_SERVICE);
        if(Build.VERSION.SDK_INT>=31&&!am.canScheduleExactAlarms()){try{startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,Uri.parse("package:"+getPackageName())));}catch(Exception ignored){}}
        try{if(Build.VERSION.SDK_INT>=23)am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,when,alarmPending());else am.setExact(AlarmManager.RTC_WAKEUP,when,alarmPending());}
        catch(SecurityException e){am.set(AlarmManager.RTC_WAKEUP,when,alarmPending());}
    }
    void cancelAlarm(){((AlarmManager)getSystemService(ALARM_SERVICE)).cancel(alarmPending());}

    GradientDrawable shape(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(radius);return d;}
    TextView text(String value,int size,int color,boolean bold){TextView t=new TextView(this);t.setText(value);t.setTextSize(size);t.setTextColor(color);if(bold)t.setTypeface(null,1);return t;}
    void buildUi(){
        theme=prefs.getInt("theme",0);
        root=new LinearLayout(this);root.setOrientation(1);root.setPadding(18,14,18,14);
        root.setOnApplyWindowInsetsListener((v,insets)->{int top=insets.getSystemWindowInsetTop();int bottom=insets.getSystemWindowInsetBottom();v.setPadding(18,14+top,18,14+bottom);return insets;});
        GradientDrawable bg=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{palettes[theme][0],palettes[theme][1]});root.setBackground(bg);
        LinearLayout header=new LinearLayout(this);header.setOrientation(1);header.setPadding(4,8,4,18);
        TextView top=text("YOUR DAY, YOUR PACE",12,0xFFDCEAF5,true);header.addView(top);
        TextView title=text("Daily Routine",32,0xFFFFFFFF,true);title.setPadding(0,5,0,2);header.addView(title);
        TextView subtitle=text("Small steps. A better day.",15,0xFFE4EDF5,false);header.addView(subtitle);
        LinearLayout headButtons=new LinearLayout(this);headButtons.setGravity(Gravity.RIGHT|Gravity.CENTER_VERTICAL);
        Button themeBtn=smallButton("Change background");themeBtn.setOnClickListener(v->chooseTheme());headButtons.addView(themeBtn);header.addView(headButtons);
        root.addView(header);

        LinearLayout card=new LinearLayout(this);card.setOrientation(1);card.setPadding(18,18,18,16);card.setBackground(shape(0xFFF9FBFE,28));
        LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);
        TextView label=text("TODAY'S CHECKLIST",12,0xFF65758B,true);row.addView(label,new LinearLayout.LayoutParams(0,-2,1));
        progress=text("0/3",14,0xFF285A76,true);row.addView(progress);card.addView(row);
        ProgressBar bar=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);bar.setMax(100);bar.setProgressTintList(android.content.res.ColorStateList.valueOf(0xFF28A879));bar.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFFE6EDF2));bar.setTag("progress");LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(-1,8);bp.topMargin=12;bp.bottomMargin=10;card.addView(bar,bp);
        list=new LinearLayout(this);list.setOrientation(1);card.addView(list);
        Button add=actionButton("+   Add a task",0xFFE8F2F8,0xFF24536B);add.setOnClickListener(v->editTask(-1));LinearLayout.LayoutParams ap=new LinearLayout.LayoutParams(-1,52);ap.topMargin=14;card.addView(add,ap);
        root.addView(card,new LinearLayout.LayoutParams(-1,-2));

        LinearLayout bottom=new LinearLayout(this);bottom.setOrientation(1);bottom.setPadding(2,16,2,0);
        TextView remind=text("REMIND ME AGAIN AFTER",11,0xFFE1ECF4,true);bottom.addView(remind);
        intervalSpinner=new Spinner(this);ArrayAdapter<String> adapter=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,intervalNames);adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);intervalSpinner.setAdapter(adapter);
        int selected=0;for(int i=0;i<intervals.length;i++)if(intervals[i]==interval())selected=i;intervalSpinner.setSelection(selected);
        intervalSpinner.setBackground(shape(0xFFFFFFFF,16));LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(-1,50);sp.topMargin=7;bottom.addView(intervalSpinner,sp);
        intervalSpinner.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){boolean first=true;public void onNothingSelected(android.widget.AdapterView<?> p){}public void onItemSelected(android.widget.AdapterView<?> p,View v,int pos,long id){if(first){first=false;return;}if(intervals[pos]==-1){customInterval();return;}prefs.edit().putInt("interval_minutes",intervals[pos]).apply();if(!allDone())scheduleNext();refresh();}});
        Button snooze=actionButton("Remind me again",0xFF163D54,0xFFFFFFFF);snooze.setOnClickListener(v->{if(!allDone()){scheduleNext();finish();}});LinearLayout.LayoutParams sb=new LinearLayout.LayoutParams(-1,52);sb.topMargin=10;bottom.addView(snooze,sb);
        status=text("",13,0xFFEAF3F8,false);status.setGravity(Gravity.CENTER);status.setPadding(0,10,0,0);bottom.addView(status);
        LinearLayout toolsRow=new LinearLayout(this);toolsRow.setOrientation(0);toolsRow.setGravity(Gravity.CENTER);toolsRow.setPadding(0,8,0,0);
        Button report=actionButton("Share app status",0x33FFFFFF,0xFFFFFFFF);report.setTextSize(12);report.setOnClickListener(v->shareStatus());
        Button backup=actionButton("Backup / restore",0x33FFFFFF,0xFFFFFFFF);backup.setTextSize(12);backup.setOnClickListener(v->backupMenu());
        LinearLayout.LayoutParams toolp=new LinearLayout.LayoutParams(0,48,1);toolp.setMargins(3,0,3,0);toolsRow.addView(report,toolp);toolsRow.addView(backup,toolp);bottom.addView(toolsRow);
        root.addView(bottom);
        ScrollView page=new ScrollView(this);page.setFillViewport(true);page.setClipToPadding(false);page.addView(root,new ScrollView.LayoutParams(-1,-2));setContentView(page);refresh();
    }
    Button smallButton(String s){Button b=new Button(this);b.setText(s);b.setTextSize(11);b.setAllCaps(false);b.setTextColor(0xFFFFFFFF);b.setBackground(shape(0x33FFFFFF,30));return b;}
    Button actionButton(String s,int bg,int fg){Button b=new Button(this);b.setText(s);b.setTextSize(15);b.setAllCaps(false);b.setTypeface(null,1);b.setTextColor(fg);b.setBackground(shape(bg,18));return b;}
    void refresh(){
        list.removeAllViews();JSONArray a=tasks();int done=completed();
        progress.setText(done+" / "+a.length()+" done");
        ProgressBar bar=(ProgressBar)((LinearLayout)list.getParent()).findViewWithTag("progress"); // fallback lookup below
        View parent=(View)list.getParent(); if(parent instanceof LinearLayout){for(int i=0;i<((LinearLayout)parent).getChildCount();i++){View x=((LinearLayout)parent).getChildAt(i);if(x instanceof ProgressBar)((ProgressBar)x).setProgress(a.length()==0?100:done*100/a.length());}}
        for(int i=0;i<a.length();i++){
            JSONObject task=a.optJSONObject(i);final String id=task.optString("id");final int index=i;boolean checked=task.optBoolean("done",false);
            LinearLayout item=new LinearLayout(this);item.setGravity(Gravity.CENTER_VERTICAL);item.setPadding(10,7,8,7);item.setBackground(shape(0xFFFFFFFF,16));LinearLayout.LayoutParams ip=new LinearLayout.LayoutParams(-1,-2);ip.bottomMargin=8;list.addView(item,ip);
            CheckBox cb=new CheckBox(this);cb.setButtonTintList(new android.content.res.ColorStateList(new int[][]{new int[]{android.R.attr.state_checked},new int[]{}},new int[]{0xFF20A477,0xFF9AAABA}));cb.setText(task.optString("text"));cb.setTextSize(15);cb.setTextColor(checked?0xFF8795A3:0xFF243447);cb.setChecked(checked);cb.setPadding(2,8,2,8);item.addView(cb,new LinearLayout.LayoutParams(0,-2,1));
            TextView more=text("•••",16,0xFF52677A,true);more.setGravity(Gravity.CENTER);item.addView(more,new LinearLayout.LayoutParams(36,44));more.setOnClickListener(v->taskMenu(index));
            cb.setOnCheckedChangeListener((button,is)->{try{JSONArray fresh=tasks();fresh.getJSONObject(index).put("done",is);saveTasks(fresh);}catch(Exception ignored){}refresh();if(allDone()){cancelAlarm();AlarmReceiver.nextMorning(this);}else scheduleNext();});
        }
        status.setText(allDone()?"Everything is complete. Enjoy your day!": "Your next reminder is in "+intervalLabel(interval())+".");
    }
    String intervalLabel(int m){return m<60?m+" minutes":m==60?"1 hour":(m/60)+"h "+(m%60==0?"":m%60+"m");}
    void editTask(int index){
        EditText input=new EditText(this);input.setSingleLine(true);input.setHint("e.g. Read for 20 minutes");
        if(index>=0)input.setText(tasks().optJSONObject(index).optString("text"));
        new AlertDialog.Builder(this).setTitle(index<0?"Add a task":"Edit task").setView(input).setNegativeButton("Cancel",null).setPositiveButton(index<0?"Add":"Save",(d,w)->{
            String value=input.getText().toString().trim();if(value.isEmpty())return;JSONArray a=tasks();
            if(index<0)addJsonTask(a,value,false);else try{a.getJSONObject(index).put("text",value);}catch(Exception ignored){}
            saveTasks(a);refresh();if(!allDone())scheduleNext();
        }).show();
    }
    void taskMenu(int index){new AlertDialog.Builder(this).setTitle("Task options").setItems(new String[]{"Edit task","Delete task"},(d,which)->{if(which==0)editTask(index);else new AlertDialog.Builder(this).setMessage("Delete this task?").setNegativeButton("Keep",null).setPositiveButton("Delete",(x,y)->{JSONArray a=tasks();a.remove(index);saveTasks(a);refresh();if(allDone()){cancelAlarm();AlarmReceiver.nextMorning(this);}else scheduleNext();}).show();}).show();}
    void customInterval(){EditText e=new EditText(this);e.setInputType(2);e.setHint("Minutes (5–360)");new AlertDialog.Builder(this).setTitle("Custom reminder interval").setView(e).setNegativeButton("Cancel",(d,w)->setSpinnerToSaved()).setPositiveButton("Save",(d,w)->{try{int n=Integer.parseInt(e.getText().toString());if(n<5||n>360)throw new Exception();prefs.edit().putInt("interval_minutes",n).apply();if(!allDone())scheduleNext();setSpinnerToSaved();refresh();}catch(Exception ex){Toast.makeText(this,"Choose between 5 and 360 minutes.",Toast.LENGTH_LONG).show();setSpinnerToSaved();}}).show();}
    void setSpinnerToSaved(){int v=interval(),pos=5;for(int i=0;i<intervals.length;i++)if(intervals[i]==v)pos=i;intervalSpinner.setSelection(pos);}
    void chooseTheme(){new AlertDialog.Builder(this).setTitle("Choose a background").setItems(themeNames,(d,which)->{theme=which;prefs.edit().putInt("theme",theme).apply();root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{palettes[theme][0],palettes[theme][1]}));}).show();}
    String statusReport(){
        String today=new SimpleDateFormat("yyyy-MM-dd",Locale.US).format(new Date());
        StringBuilder s=new StringBuilder("DAILY ROUTINE STATUS\\n");
        s.append("App: Daily Routine 1.1\\nDate: ").append(today).append("\\n");
        s.append("Reminder interval: ").append(intervalLabel(interval())).append("\\n");
        s.append("Background: ").append(themeNames[Math.max(0,Math.min(theme,themeNames.length-1))]).append("\\n");
        s.append("Completed: ").append(completed()).append("/").append(tasks().length()).append("\\n");
        s.append("All tasks complete: ").append(allDone()?"Yes":"No").append("\\n");
        s.append("Tasks:\\n");JSONArray a=tasks();
        for(int i=0;i<a.length();i++){JSONObject t=a.optJSONObject(i);s.append(t.optBoolean("done")?"[x] ":"[ ] ").append(t.optString("text")).append("\\n");}
        s.append("\\nNo phone-wide data is included. This report is generated only when you tap Share.");
        return s.toString();
    }
    void shareStatus(){
        Intent i=new Intent(Intent.ACTION_SEND);i.setType("text/plain");i.putExtra(Intent.EXTRA_SUBJECT,"Daily Routine status");i.putExtra(Intent.EXTRA_TEXT,statusReport());
        startActivity(Intent.createChooser(i,"Share status with ChatGPT"));
    }
    void backupMenu(){
        new AlertDialog.Builder(this).setTitle("Your data").setItems(new String[]{"Create backup file","Restore from backup file"},(d,w)->{
            if(w==0){Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType("application/json");i.putExtra(Intent.EXTRA_TITLE,"daily-routine-backup.json");startActivityForResult(i,41);}
            else {Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType("application/json");startActivityForResult(i,42);}
        }).show();
    }
    @Override protected void onActivityResult(int requestCode,int resultCode,Intent data){
        super.onActivityResult(requestCode,resultCode,data);
        if(resultCode!=RESULT_OK||data==null||data.getData()==null)return;
        try{
            if(requestCode==41){
                JSONObject backup=new JSONObject();backup.put("format","daily-routine-backup-v1");backup.put("day",prefs.getString("day",""));backup.put("tasks",tasks());backup.put("interval_minutes",interval());backup.put("theme",theme);
                try(java.io.OutputStream out=getContentResolver().openOutputStream(data.getData())){out.write(backup.toString(2).getBytes(java.nio.charset.StandardCharsets.UTF_8));}
                Toast.makeText(this,"Backup saved.",Toast.LENGTH_LONG).show();
            } else if(requestCode==42){
                StringBuilder raw=new StringBuilder();try(java.io.InputStream in=getContentResolver().openInputStream(data.getData());java.io.BufferedReader r=new java.io.BufferedReader(new java.io.InputStreamReader(in,java.nio.charset.StandardCharsets.UTF_8))){String line;while((line=r.readLine())!=null)raw.append(line);}
                JSONObject backup=new JSONObject(raw.toString());if(!"daily-routine-backup-v1".equals(backup.optString("format")))throw new Exception("Unsupported backup file");
                JSONArray restored=backup.getJSONArray("tasks");for(int n=0;n<restored.length();n++){JSONObject t=restored.getJSONObject(n);if(!t.has("text"))throw new Exception("Invalid task data");if(!t.has("id"))t.put("id",UUID.randomUUID().toString());}
                prefs.edit().putString("tasks",restored.toString()).putInt("interval_minutes",Math.max(5,Math.min(360,backup.optInt("interval_minutes",60)))).putInt("theme",Math.max(0,Math.min(3,backup.optInt("theme",0)))).apply();
                theme=prefs.getInt("theme",0);root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{palettes[theme][0],palettes[theme][1]}));refresh();if(allDone()){cancelAlarm();AlarmReceiver.nextMorning(this);}else scheduleNext();
                Toast.makeText(this,"Backup restored.",Toast.LENGTH_LONG).show();
            }
        }catch(Exception e){Toast.makeText(this,"Could not use that backup file: "+e.getMessage(),Toast.LENGTH_LONG).show();}
    }
    void createChannel(){if(Build.VERSION.SDK_INT>=26){NotificationChannel c=new NotificationChannel("routine_alarm","Daily Routine reminders",NotificationManager.IMPORTANCE_HIGH);c.setDescription("Reminders for your daily checklist");c.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);((NotificationManager)getSystemService(NOTIFICATION_SERVICE)).createNotificationChannel(c);}}
}