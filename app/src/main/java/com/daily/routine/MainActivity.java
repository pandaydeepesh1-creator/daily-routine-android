package com.daily.routine;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.ColorDrawable;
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
        if(allDone()||!activationReached()) AlarmReceiver.nextMorning(this); else scheduleNext();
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
    void addJsonTask(JSONArray a,String name,boolean done){JSONObject o=new JSONObject();try{o.put("id",UUID.randomUUID().toString());o.put("text",name);o.put("emoji",emojiFor(name));o.put("done",done);a.put(o);}catch(Exception ignored){}}
    JSONArray tasks(){try{return new JSONArray(prefs.getString("tasks","[]"));}catch(Exception e){return new JSONArray();}}
    void saveTasks(JSONArray a){prefs.edit().putString("tasks",a.toString()).apply();}
    boolean allDone(){JSONArray a=tasks();if(a.length()==0)return true;for(int i=0;i<a.length();i++)if(!a.optJSONObject(i).optBoolean("done",false))return false;return true;}
    int completed(){JSONArray a=tasks();int n=0;for(int i=0;i<a.length();i++)if(a.optJSONObject(i).optBoolean("done",false))n++;return n;}
    int interval(){return prefs.getInt("interval_minutes",60);}
    int activationHour(){return prefs.getInt("activation_hour",8);}
    int activationMinute(){return prefs.getInt("activation_minute",0);}
    boolean activationReached(){Calendar c=Calendar.getInstance();return c.get(Calendar.HOUR_OF_DAY)*60+c.get(Calendar.MINUTE)>=activationHour()*60+activationMinute();}
    String activationLabel(){return String.format(Locale.getDefault(),"%02d:%02d %s",((activationHour()+11)%12)+1,activationMinute(),activationHour()<12?"AM":"PM");}
    void chooseActivationTime(){Calendar c=Calendar.getInstance();new TimePickerDialog(this,(view,hour,minute)->{prefs.edit().putInt("activation_hour",hour).putInt("activation_minute",minute).apply();cancelAlarm();if(activationReached()&&!allDone())scheduleNext();else AlarmReceiver.nextMorning(this);buildUi();},activationHour(),activationMinute(),false).show();}
    void scheduleNext(){if(!allDone()&&activationReached())setAlarm(System.currentTimeMillis()+interval()*60*1000L);else if(!allDone())AlarmReceiver.nextMorning(this);}
    PendingIntent alarmPending(){Intent i=new Intent(this,AlarmReceiver.class);return PendingIntent.getBroadcast(this,1,i,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);}
    void setAlarm(long when){
        AlarmManager am=(AlarmManager)getSystemService(ALARM_SERVICE);
        if(Build.VERSION.SDK_INT>=31&&!am.canScheduleExactAlarms()){try{startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,Uri.parse("package:"+getPackageName())));}catch(Exception ignored){}}
        try{if(Build.VERSION.SDK_INT>=23)am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,when,alarmPending());else am.setExact(AlarmManager.RTC_WAKEUP,when,alarmPending());}
        catch(SecurityException e){am.set(AlarmManager.RTC_WAKEUP,when,alarmPending());}
    }
    void cancelAlarm(){((AlarmManager)getSystemService(ALARM_SERVICE)).cancel(alarmPending());}

    int themePaperColor(int t){return t==1?0xFFE7F1F5:t==2?0xFFF0EAF5:t==3?0xFFE5EEE5:0xFFF3E8D8;}
    GradientDrawable shape(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(radius);return d;}
    TextView text(String value,int size,int color,boolean bold){TextView t=new TextView(this);t.setText(value);t.setTextSize(size);t.setTextColor(color);if(bold)t.setTypeface(null,1);return t;}
    void buildUi(){
        theme=prefs.getInt("theme",0);
        root=new LinearLayout(this);root.setOrientation(1);root.setPadding(22,18,22,22);
        root.setBackgroundColor(themePaperColor(theme));
        root.setClipChildren(false); root.setClipToPadding(false);
        LinearLayout header=new LinearLayout(this);header.setOrientation(1);header.setGravity(Gravity.CENTER_HORIZONTAL);header.setPadding(4,18,4,18);
        TextView eyebrow=text("A LITTLE SPACE FOR YOURSELF  •  "+new SimpleDateFormat("EEEE, d MMMM",Locale.getDefault()).format(new Date()).toUpperCase(Locale.getDefault()),10,0xFF668174,true);eyebrow.setGravity(Gravity.CENTER);header.addView(eyebrow);
        TextView title=text("Create your daily\nhabits & goals.",31,0xFF263B32,false);title.setGravity(Gravity.CENTER);title.setLineSpacing(3,1.0f);title.setPadding(0,18,0,8);header.addView(title);
        TextView subtitle=text("Small promises. Beautifully kept.",15,0xFF64776D,false);subtitle.setGravity(Gravity.CENTER);header.addView(subtitle);
        Button themeBtn=smallButton("✦   "+new String[]{"Botanical","Sky","Lavender","Forest"}[Math.max(0,Math.min(3,theme))]+" theme  ·  Change");themeBtn.setTextColor(0xFF48695B);themeBtn.setBackground(shape(0x44FFFFFF,28));themeBtn.setOnClickListener(v->chooseTheme());
        Button activation=smallButton("◷   Morning starts at  "+activationLabel()+"   ·  Change");activation.setTextColor(0xFF48695B);activation.setBackground(shape(0x44FFFFFF,28));activation.setOnClickListener(v->chooseActivationTime());
        LinearLayout.LayoutParams ahp=new LinearLayout.LayoutParams(-2,40);ahp.topMargin=7;header.addView(activation,ahp);
        LinearLayout.LayoutParams thp=new LinearLayout.LayoutParams(-2,42);thp.topMargin=15;header.addView(themeBtn,thp);root.addView(header);
        LinearLayout section=new LinearLayout(this);section.setOrientation(1);section.setPadding(2,10,2,8);section.setBackgroundColor(Color.TRANSPARENT);section.setVisibility(View.VISIBLE);
        LinearLayout sectionHead=new LinearLayout(this);sectionHead.setGravity(Gravity.CENTER_VERTICAL);sectionHead.setBackgroundColor(Color.TRANSPARENT);
        TextView label=text("YOUR DAILY PROMISES",11,0xFF708278,true);sectionHead.addView(label,new LinearLayout.LayoutParams(0,-2,1));
        progress=text("0 / 3",12,0xFF5F7C6D,true);sectionHead.addView(progress);section.addView(sectionHead);
        View line=new View(this);line.setBackground(shape(0x557A9A86,8));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,3);lp.topMargin=10;lp.bottomMargin=18;section.addView(line);
        list=new LinearLayout(this);list.setOrientation(1);list.setVisibility(View.VISIBLE);list.setBackground(new ColorDrawable(Color.TRANSPARENT));list.setMinimumHeight(0);list.setClipChildren(false);section.addView(list,new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,LinearLayout.LayoutParams.WRAP_CONTENT));
        LinearLayout addRow=new LinearLayout(this);addRow.setOrientation(0);addRow.setGravity(Gravity.CENTER_VERTICAL);addRow.setBackgroundColor(Color.TRANSPARENT);addRow.setPadding(8,8,8,8);
        TextView plus=text("+",27,0xFF547665,false);plus.setGravity(Gravity.CENTER);plus.setBackground(shape(0xCCFFFFFF,100));addRow.addView(plus,new LinearLayout.LayoutParams(48,48));
        TextView addLabel=text("Add a habit",15,0xFF547665,true);LinearLayout.LayoutParams alp=new LinearLayout.LayoutParams(-2,-2);alp.leftMargin=13;addRow.addView(addLabel,alp);
        addRow.setOnClickListener(v->editTask(-1));addRow.setFocusable(true);LinearLayout.LayoutParams arp=new LinearLayout.LayoutParams(-1,-2);arp.topMargin=7;section.addView(addRow,arp);root.addView(section);
        LinearLayout reminder=new LinearLayout(this);reminder.setOrientation(1);reminder.setPadding(2,22,2,0);
        TextView remind=text("A GENTLE NUDGE",11,0xFF668174,true);reminder.addView(remind);
        TextView hint=text("When should I remind you again?",14,0xFF64776D,false);LinearLayout.LayoutParams hp=new LinearLayout.LayoutParams(-1,-2);hp.topMargin=7;hp.bottomMargin=12;reminder.addView(hint,hp);
        HorizontalScrollView choicesScroll=new HorizontalScrollView(this);choicesScroll.setHorizontalScrollBarEnabled(false);LinearLayout choices=new LinearLayout(this);choices.setGravity(Gravity.CENTER_VERTICAL);
        String[] labels={"25 min","45 min","1 hour","90 min","2 hours"};int[] values={25,45,60,90,120};
        for(int i=0;i<labels.length;i++){final int value=values[i];Button choice=actionButton(labels[i],interval()==value?0xFF547665:0x66FFFFFF,interval()==value?0xFFFFFFFF:0xFF49695A);choice.setTextSize(12);choice.setMinWidth(0);choice.setPadding(13,0,13,0);LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(-2,42);cp.rightMargin=7;choices.addView(choice,cp);choice.setOnClickListener(v->{prefs.edit().putInt("interval_minutes",value).apply();if(!allDone())scheduleNext();buildUi();});}
        choicesScroll.addView(choices);reminder.addView(choicesScroll);
        Button custom=smallButton("＋  Custom time");custom.setTextColor(0xFF547665);custom.setBackground(shape(0x55FFFFFF,24));LinearLayout.LayoutParams cup=new LinearLayout.LayoutParams(-2,40);cup.topMargin=10;reminder.addView(custom,cup);custom.setOnClickListener(v->customInterval());
        Button snooze=actionButton("Remind me later  →",0xFF547665,0xFFFFFFFF);snooze.setTextSize(14);snooze.setOnClickListener(v->{if(!allDone()){scheduleNext();finish();}});LinearLayout.LayoutParams sb=new LinearLayout.LayoutParams(-1,48);sb.topMargin=14;reminder.addView(snooze,sb);
        status=text("",12,0xFF60786A,false);status.setGravity(Gravity.CENTER);status.setPadding(0,10,0,0);reminder.addView(status);
        LinearLayout tools=new LinearLayout(this);tools.setGravity(Gravity.CENTER);tools.setPadding(0,12,0,4);
        Button report=smallButton("Share progress");report.setTextColor(0xFF547665);report.setOnClickListener(v->shareStatus());
        Button backup=smallButton("Backup / restore");backup.setTextColor(0xFF547665);backup.setOnClickListener(v->backupMenu());
        LinearLayout.LayoutParams tp=new LinearLayout.LayoutParams(0,42,1);tp.setMargins(3,0,3,0);tools.addView(report,tp);tools.addView(backup,tp);reminder.addView(tools);root.addView(reminder);
        ScrollView page=new ScrollView(this);page.setFillViewport(true);page.setClipToPadding(false);page.setBackgroundColor(0x00000000);page.addView(root,new ScrollView.LayoutParams(-1,-2));setContentView(page);refresh();
    }
    Button smallButton(String s){Button b=new Button(this);b.setText(s);b.setTextSize(11);b.setAllCaps(false);b.setTextColor(0xFFFFFFFF);b.setBackground(shape(0x33FFFFFF,30));return b;}
    Button actionButton(String s,int bg,int fg){Button b=new Button(this);b.setText(s);b.setTextSize(15);b.setAllCaps(false);b.setTypeface(null,1);b.setTextColor(fg);b.setBackground(shape(bg,18));return b;}
    int dp(float value){return (int)(value*getResources().getDisplayMetrics().density+0.5f);}
    void refresh(){
        list.removeAllViews();
        list.setOrientation(LinearLayout.VERTICAL);
        list.setVisibility(View.VISIBLE);
        list.setBackgroundColor(Color.TRANSPARENT);
        JSONArray a=tasks();
        int done=completed();
        progress.setText(done+" / "+a.length()+" complete");

        for(int i=0;i<a.length();i++){
            JSONObject task=a.optJSONObject(i);
            if(task==null) continue;
            final int index=i;
            final String taskName=task.optString("text","Untitled task");
            final boolean checked=task.optBoolean("done",false);

            LinearLayout item=new LinearLayout(this);
            item.setOrientation(LinearLayout.HORIZONTAL);
            item.setGravity(Gravity.CENTER_VERTICAL);
            item.setPadding(dp(6),dp(6),dp(6),dp(6));
            item.setMinimumHeight(dp(68));
            item.setBackgroundColor(Color.TRANSPARENT);
            item.setVisibility(View.VISIBLE);
            LinearLayout.LayoutParams rowParams=new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,dp(72));
            rowParams.bottomMargin=dp(5);
            list.addView(item,rowParams);

            TextView check=text(checked?"✓":"",22,Color.WHITE,true);
            check.setGravity(Gravity.CENTER);
            check.setBackground(circle(checked?0xFF739B83:Color.TRANSPARENT,0xFF82998D));
            item.addView(check,new LinearLayout.LayoutParams(dp(42),dp(42)));

            TextView taskText=text(taskName,18,checked?0xFF829188:0xFF263B32,!checked);
            taskText.setGravity(Gravity.CENTER_VERTICAL);
            taskText.setMaxLines(2);
            taskText.setEllipsize(android.text.TextUtils.TruncateAt.END);
            taskText.setPadding(dp(14),0,dp(4),0);
            LinearLayout.LayoutParams textParams=new LinearLayout.LayoutParams(
                0,LinearLayout.LayoutParams.MATCH_PARENT,1f);
            item.addView(taskText,textParams);

            String emoji=task.optString("emoji",emojiFor(taskName));
            TextView taskEmoji=text(emoji,20,0xFF263B32,false);
            taskEmoji.setGravity(Gravity.CENTER);
            item.addView(taskEmoji,new LinearLayout.LayoutParams(dp(34),dp(42)));

            TextView more=text("⋯",22,0xFF71877A,true);
            more.setGravity(Gravity.CENTER);
            item.addView(more,new LinearLayout.LayoutParams(dp(36),dp(42)));
            more.setOnClickListener(v->taskMenu(index));

            item.setOnClickListener(v->{
                try{
                    JSONArray fresh=tasks();
                    JSONObject t=fresh.getJSONObject(index);
                    boolean now=!t.optBoolean("done",false);
                    t.put("done",now);
                    if(!t.has("emoji")) t.put("emoji",emojiFor(t.optString("text")));
                    saveTasks(fresh);
                }catch(Exception ignored){}
                refresh();
                if(allDone()){
                    cancelAlarm();
                    AlarmReceiver.nextMorning(this);
                }else{
                    scheduleNext();
                }
            });
        }
        status.setText(allDone()?"✓  All done. Enjoy the rest of your day.":"I'll gently remind you in "+intervalLabel(interval())+".");
    }
    GradientDrawable circle(int color,int stroke){GradientDrawable d=new GradientDrawable();d.setShape(GradientDrawable.OVAL);d.setColor(color);d.setStroke(2,stroke);return d;}
    String emojiFor(String value){String s=value.toLowerCase(Locale.ROOT);if(s.contains("water")||s.contains("drink"))return "💧";if(s.contains("medicine")||s.contains("medic")||s.contains("pill"))return "💊";if(s.contains("walk")||s.contains("run")||s.contains("exercise")||s.contains("gym"))return "🚶";if(s.contains("read")||s.contains("book")||s.contains("study"))return "📖";if(s.contains("bed")||s.contains("sleep"))return "🛏️";if(s.contains("meditat"))return "🧘";if(s.contains("food")||s.contains("meal")||s.contains("cook"))return "🥗";return "✨";}
    String intervalLabel(int m){return m<60?m+" minutes":m==60?"1 hour":(m/60)+"h "+(m%60==0?"":m%60+"m");}
    void editTask(int index){
        LinearLayout fields=new LinearLayout(this);fields.setOrientation(1);fields.setPadding(22,8,22,0);
        EditText input=new EditText(this);input.setSingleLine(true);input.setHint("What would you like to do?");
        EditText emoji=new EditText(this);emoji.setSingleLine(true);emoji.setHint("Emoji  ·  e.g. 💧  📖  🌿");emoji.setTextSize(18);
        if(index>=0){JSONObject t=tasks().optJSONObject(index);input.setText(t.optString("text"));emoji.setText(t.optString("emoji",emojiFor(t.optString("text"))));}
        fields.addView(input);fields.addView(emoji);
        new AlertDialog.Builder(this).setTitle(index<0?"Add a habit":"Edit habit").setView(fields).setNegativeButton("Cancel",null).setPositiveButton(index<0?"Add habit":"Save",(d,w)->{
            String value=input.getText().toString().trim();if(value.isEmpty())return;String symbol=emoji.getText().toString().trim();if(symbol.isEmpty())symbol=emojiFor(value);JSONArray a=tasks();
            if(index<0){addJsonTask(a,value,false);try{a.getJSONObject(a.length()-1).put("emoji",symbol);}catch(Exception ignored){}}
            else try{a.getJSONObject(index).put("text",value);a.getJSONObject(index).put("emoji",symbol);}catch(Exception ignored){}
            saveTasks(a);refresh();if(!allDone())scheduleNext();
        }).show();
    }
    void taskMenu(int index){new AlertDialog.Builder(this).setTitle("Task options").setItems(new String[]{"Edit task","Delete task"},(d,which)->{if(which==0)editTask(index);else new AlertDialog.Builder(this).setMessage("Delete this task?").setNegativeButton("Keep",null).setPositiveButton("Delete",(x,y)->{JSONArray a=tasks();a.remove(index);saveTasks(a);refresh();if(allDone()){cancelAlarm();AlarmReceiver.nextMorning(this);}else scheduleNext();}).show();}).show();}
    void customInterval(){
        EditText e=new EditText(this);e.setInputType(2);e.setSingleLine(true);e.setHint("Minutes (5–360)");e.setText(String.valueOf(interval()));
        new AlertDialog.Builder(this).setTitle("Choose your own reminder").setMessage("Enter how many minutes should pass before the next gentle reminder.").setView(e).setNegativeButton("Cancel",null).setPositiveButton("Save",(d,w)->{try{int n=Integer.parseInt(e.getText().toString());if(n<5||n>360)throw new Exception();prefs.edit().putInt("interval_minutes",n).apply();if(!allDone())scheduleNext();buildUi();}catch(Exception ex){Toast.makeText(this,"Choose between 5 and 360 minutes.",Toast.LENGTH_LONG).show();}}).show();
    }
    void setSpinnerToSaved(){int v=interval(),pos=5;for(int i=0;i<intervals.length;i++)if(intervals[i]==v)pos=i;intervalSpinner.setSelection(pos);}
    void chooseTheme(){
        String[] choices={"Botanical  ·  warm paper & leaves","Sky  ·  soft blue & clouds","Lavender  ·  floral & calm","Forest  ·  sage & nature"};
        new AlertDialog.Builder(this).setTitle("Choose your atmosphere").setItems(choices,(d,which)->{theme=which;prefs.edit().putInt("theme",theme).apply();buildUi();}).show();
    }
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
                theme=prefs.getInt("theme",0);root.setBackgroundColor(themePaperColor(theme));refresh();if(allDone()){cancelAlarm();AlarmReceiver.nextMorning(this);}else scheduleNext();
                Toast.makeText(this,"Backup restored.",Toast.LENGTH_LONG).show();
            }
        }catch(Exception e){Toast.makeText(this,"Could not use that backup file: "+e.getMessage(),Toast.LENGTH_LONG).show();}
    }
    void createChannel(){if(Build.VERSION.SDK_INT>=26){NotificationChannel c=new NotificationChannel("routine_alarm","Daily Routine reminders",NotificationManager.IMPORTANCE_HIGH);c.setDescription("Reminders for your daily checklist");c.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);((NotificationManager)getSystemService(NOTIFICATION_SERVICE)).createNotificationChannel(c);}}

    static class ThemeBackground extends android.graphics.drawable.Drawable {
        int theme; Paint p=new Paint(3);
        ThemeBackground(int t){theme=t;}
        @Override public void draw(Canvas c){
            Rect b=getBounds();float w=b.width(),h=b.height();
            int paper=theme==1?0xFFE7F1F5:theme==2?0xFFF0EAF5:theme==3?0xFFE5EEE5:0xFFF3E8D8;
            c.drawColor(paper);
            if(theme==0||theme==3){
                p.setColor(theme==0?0xFFD9E7D8:0xFFC8DCCB);p.setStrokeWidth(3);p.setStyle(Paint.Style.STROKE);
                Path stem=new Path();stem.moveTo(w*.08f,h*1.03f);stem.quadTo(w*.20f,h*.86f,w*.30f,h*.72f);c.drawPath(stem,p);
                p.setStyle(Paint.Style.FILL);
                for(int i=0;i<7;i++){float y=h*(.95f-i*.035f);float x=w*(.12f+i*.025f);c.save();c.rotate(-28+i*5,x,y);c.drawOval(x-13,y-35,x+13,y+35,p);c.restore();}
                p.setColor(0x33FFFFFF);for(int i=0;i<18;i++)c.drawCircle(w*(.12f+(i%5)*.17f),h*(.12f+(i/5)*.11f),2,p);
            }else if(theme==1){
                p.setColor(0x99FFFFFF);for(int i=0;i<4;i++){float x=w*(.18f+i*.23f),y=h*(.84f+(i%2)*.05f);c.drawCircle(x,y,22,p);c.drawCircle(x+23,y-7,28,p);c.drawCircle(x+47,y,20,p);}
            }else{
                p.setColor(0x33FFFFFF);for(int i=0;i<35;i++)c.drawCircle(w*((i*37)%100)/100f,h*((i*19)%100)/100f,2+(i%3),p);
            }
        }
        @Override public void setAlpha(int a){}
        @Override public void setColorFilter(android.graphics.ColorFilter f){}
        @Override public int getOpacity(){return android.graphics.PixelFormat.OPAQUE;}
    }
}