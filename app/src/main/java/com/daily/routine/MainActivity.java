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
    String[] themeNames={"Botanical","Sky","Lavender","Forest"};

    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON|WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED|WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        prefs=getSharedPreferences("routine",0);
        ensureToday(); ensureTasks(); createChannel(); buildUi();
        if(Build.VERSION.SDK_INT>=33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS")!=android.content.pm.PackageManager.PERMISSION_GRANTED) requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"},10);
        if(Build.VERSION.SDK_INT>=23 && !Settings.canDrawOverlays(this)) {
            new AlertDialog.Builder(this)
                .setTitle("Allow full-screen checklist")
                .setMessage("Daily Routine needs permission to display your checklist over other apps when morning activation or a reminder is due. It will not read or control other apps.")
                .setNegativeButton("Not now",null)
                .setPositiveButton("Allow", (d,w)->{
                    Intent permission=new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:"+getPackageName()));
                    startActivity(permission);
                }).show();
        }
        if(allDone()||!activationReached()) AlarmReceiver.nextMorning(this); else AlarmReceiver.resumeReminder(this);
    }

    @Override protected void onResume(){
        super.onResume();
        if(prefs==null) return;
        if(Build.VERSION.SDK_INT>=23 && Settings.canDrawOverlays(this)
            && activationReached() && !allDone()
            && !RoutineState.todayKey().equals(prefs.getString("unlock_notice_day",""))){
            RoutineOverlayService.launch(this);
            prefs.edit().putString("unlock_notice_day",RoutineState.todayKey()).apply();
        }
    }

    void ensureToday(){ RoutineState.ensureToday(this); }
    void ensureTasks(){
        // New installs start with an empty, personal checklist.
        if(!prefs.getBoolean("tasks_initialized",false)){
            if(tasks().length()==0) prefs.edit().putString("tasks","[]").apply();
            prefs.edit().putBoolean("tasks_initialized",true).apply();
        }
        // One-time migration: remove only the three former built-in starter
        // habits, preserving every other habit the user may have added.
        if(!prefs.getBoolean("starter_habits_removed_v1",false)){
            JSONArray existing=tasks();
            JSONArray kept=new JSONArray();
            for(int i=0;i<existing.length();i++){
                JSONObject item=existing.optJSONObject(i);
                if(item==null) continue;
                String name=item.optString("text","").trim();
                boolean starter=name.equalsIgnoreCase("Drink vinegar water")
                    || name.equalsIgnoreCase("Take my medicine before meal")
                    || name.equalsIgnoreCase("Go for a walk");
                if(!starter) kept.put(item);
            }
            prefs.edit().putString("tasks",kept.toString())
                .putBoolean("starter_habits_removed_v1",true).apply();
        }
    }
    void addJsonTask(JSONArray a,String name,boolean done){JSONObject o=new JSONObject();try{o.put("id",UUID.randomUUID().toString());o.put("text",name);o.put("emoji",emojiFor(name));o.put("done",done);a.put(o);}catch(Exception ignored){}}
    JSONArray tasks(){try{return new JSONArray(prefs.getString("tasks","[]"));}catch(Exception e){return new JSONArray();}}
    void saveTasks(JSONArray a){prefs.edit().putString("tasks",a.toString()).apply();}
    boolean allDone(){return RoutineState.allDone(this);}
    int completed(){JSONArray a=tasks();int n=0;for(int i=0;i<a.length();i++)if(a.optJSONObject(i).optBoolean("done",false))n++;return n;}
    int interval(){return RoutineState.intervalMinutes(this);}
    int activationHour(){return prefs.getInt("activation_hour",8);}
    int activationMinute(){return prefs.getInt("activation_minute",0);}
    boolean activationReached(){Calendar c=Calendar.getInstance();return c.get(Calendar.HOUR_OF_DAY)*60+c.get(Calendar.MINUTE)>=activationHour()*60+activationMinute();}
    String activationLabel(){return String.format(Locale.getDefault(),"%02d:%02d %s",((activationHour()+11)%12)+1,activationMinute(),activationHour()<12?"AM":"PM");}
    void chooseActivationTime(){Calendar c=Calendar.getInstance();new TimePickerDialog(this,(view,hour,minute)->{prefs.edit().putInt("activation_hour",hour).putInt("activation_minute",minute).apply();cancelAlarm();if(activationReached()&&!allDone())scheduleNext();else AlarmReceiver.nextMorning(this);buildUi();},activationHour(),activationMinute(),false).show();}
    void scheduleNext(){AlarmReceiver.scheduleNextReminder(this);}
    PendingIntent alarmPending(){Intent i=new Intent(this,AlarmReceiver.class);return PendingIntent.getBroadcast(this,1,i,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);}
    void setAlarm(long when){
        AlarmManager am=(AlarmManager)getSystemService(ALARM_SERVICE);
        if(Build.VERSION.SDK_INT>=31&&!am.canScheduleExactAlarms()){try{startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,Uri.parse("package:"+getPackageName())));}catch(Exception ignored){}}
        try{if(Build.VERSION.SDK_INT>=23)am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,when,alarmPending());else am.setExact(AlarmManager.RTC_WAKEUP,when,alarmPending());}
        catch(SecurityException e){am.set(AlarmManager.RTC_WAKEUP,when,alarmPending());}
    }
    void cancelAlarm(){((AlarmManager)getSystemService(ALARM_SERVICE)).cancel(alarmPending());}

    int themePaperColor(int t){return t==1?0xFFEAF3F7:t==2?0xFFF2ECF8:t==3?0xFFE8F0E5:0xFFF5EBDD;}
    int themeInkColor(int t){return t==1?0xFF294B5A:t==2?0xFF514064:t==3?0xFF314A38:0xFF35483A;}
    int themeAccentColor(int t){return t==1?0xFF54899B:t==2?0xFF8B72A8:t==3?0xFF63865E:0xFF6C8A69;}
    int themeCardColor(int t){return t==1?0xFFF8FCFD:t==2?0xFFFFFCFF:t==3?0xFFF8FBF5:0xFFFFFCF5;}
    int themeDoneColor(int t){return t==1?0xFFD8E9EC:t==2?0xFFE8DFF0:t==3?0xFFDCE8D7:0xFFDCE8D9;}
    GradientDrawable circle(int fill,int stroke){GradientDrawable d=new GradientDrawable();d.setShape(GradientDrawable.OVAL);d.setColor(fill);d.setStroke(dp(2),stroke);return d;}
    GradientDrawable shape(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(radius);return d;}
    GradientDrawable oval(int color){GradientDrawable d=new GradientDrawable();d.setShape(GradientDrawable.OVAL);d.setColor(color);return d;}
    TextView text(String value,int size,int color,boolean bold){TextView t=new TextView(this);t.setText(value);t.setTextSize(size);t.setTextColor(color);if(bold)t.setTypeface(null,1);return t;}
    void applySystemBarInsets(){
        if(Build.VERSION.SDK_INT>=30){
            getWindow().setDecorFitsSystemWindows(false);
            getWindow().setStatusBarColor(Color.TRANSPARENT);
            getWindow().setNavigationBarColor(Color.TRANSPARENT);
            getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
            );
            root.setOnApplyWindowInsetsListener((view,insets)->{
                android.graphics.Insets bars=insets.getInsets(android.view.WindowInsets.Type.systemBars());
                view.setPadding(dp(18),bars.top+dp(8),dp(18),bars.bottom+dp(12));
                return insets;
            });
        }else{
            root.setFitsSystemWindows(true);
            root.setPadding(dp(18),dp(12),dp(18),dp(12));
        }
    }

    void buildUi(){
        theme=prefs.getInt("theme",0);
        root=new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18),dp(8),dp(18),dp(12));
        root.setBackground(new ThemeBackground(theme));
        root.setClipToPadding(false);
        applySystemBarInsets();

        LinearLayout header=new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setGravity(Gravity.CENTER_HORIZONTAL);
        header.setPadding(dp(2),dp(4),dp(2),dp(8));

        TextView eyebrow=text("A LITTLE SPACE FOR YOURSELF  •  "+new SimpleDateFormat("EEEE, d MMMM",Locale.getDefault()).format(new Date()).toUpperCase(Locale.getDefault()),10,themeAccentColor(theme),true);
        eyebrow.setGravity(Gravity.CENTER);
        header.addView(eyebrow);

        TextView title=text("A calmer start,\none habit at a time.",25,themeInkColor(theme),false);
        title.setGravity(Gravity.CENTER);
        title.setLineSpacing(1,1.0f);
        title.setPadding(0,dp(5),0,dp(3));
        header.addView(title);

        LinearLayout settings=new LinearLayout(this);
        settings.setOrientation(LinearLayout.HORIZONTAL);
        settings.setGravity(Gravity.CENTER);
        TextView activation=text("Morning starts from\n"+activationLabel(),12,themeInkColor(theme),true);
        activation.setGravity(Gravity.CENTER);
        activation.setIncludeFontPadding(false);
        activation.setPadding(dp(12),dp(8),dp(12),dp(8));
        activation.setBackground(shape(0xCCFFFFFF,dp(28)));
        activation.setMinHeight(dp(56));
        activation.setClickable(true);
        activation.setFocusable(true);
        activation.setOnClickListener(v->chooseActivationTime());
        activation.setContentDescription("Morning starts from "+activationLabel()+". Change activation time.");
        TextView themeBtn=text("✦  "+themeNames[Math.max(0,Math.min(3,theme))],13,themeInkColor(theme),true);
        themeBtn.setGravity(Gravity.CENTER);
        themeBtn.setIncludeFontPadding(false);
        themeBtn.setPadding(dp(12),dp(8),dp(12),dp(8));
        themeBtn.setBackground(shape(0xCCFFFFFF,dp(28)));
        themeBtn.setMinHeight(dp(56));
        themeBtn.setClickable(true);
        themeBtn.setFocusable(true);
        themeBtn.setOnClickListener(v->chooseTheme());
        LinearLayout.LayoutParams settingParams=new LinearLayout.LayoutParams(0,dp(56),1);
        settingParams.setMargins(dp(3),dp(5),dp(3),0);
        settings.addView(activation,settingParams);
        LinearLayout.LayoutParams themeParams=new LinearLayout.LayoutParams(0,dp(56),1);
        themeParams.setMargins(dp(3),dp(5),dp(3),0);
        settings.addView(themeBtn,themeParams);
        header.addView(settings);
        root.addView(header,new LinearLayout.LayoutParams(-1,-2));

        ScrollView page=new ScrollView(this);
        page.setFillViewport(true);
        page.setClipToPadding(false);
        page.setVerticalScrollBarEnabled(false);
        page.setBackgroundColor(Color.TRANSPARENT);

        LinearLayout content=new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.CENTER_VERTICAL);
        content.setPadding(0,dp(8),0,dp(12));

        LinearLayout card=new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16),dp(16),dp(16),dp(14));
        card.setBackground(shape(themeCardColor(theme),dp(26)));
        card.setElevation(dp(3));

        LinearLayout cardHeading=new LinearLayout(this);
        cardHeading.setGravity(Gravity.CENTER_VERTICAL);
        TextView label=text("YOUR DAILY CHECKLIST",12,themeAccentColor(theme),true);
        cardHeading.addView(label,new LinearLayout.LayoutParams(0,-2,1));
        progress=text("0 / 3 complete",13,themeInkColor(theme),true);
        cardHeading.addView(progress);
        card.addView(cardHeading);

        TextView instruction=text("Small promises, one at a time.",13,themeInkColor(theme),false);
        instruction.setPadding(0,dp(5),0,dp(12));
        card.addView(instruction);

        list=new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setBackgroundColor(Color.TRANSPARENT);
        card.addView(list,new LinearLayout.LayoutParams(-1,-2));
        content.addView(card,new LinearLayout.LayoutParams(-1,-2));
        page.addView(content,new ScrollView.LayoutParams(-1,-1));
        root.addView(page,new LinearLayout.LayoutParams(-1,0,1));

        LinearLayout reminderPanel=new LinearLayout(this);
        reminderPanel.setOrientation(LinearLayout.VERTICAL);
        reminderPanel.setPadding(dp(2),dp(10),dp(2),dp(2));
        TextView reminderTitle=text("KEEP ME ON TRACK",11,themeAccentColor(theme),true);
        reminderTitle.setGravity(Gravity.CENTER);
        reminderPanel.addView(reminderTitle);

        boolean hasHabits=tasks().length()>0;
        Button reminderButton=actionButton(!hasHabits?"Add a habit to begin":(allDone()?"All tasks completed":reminderButtonLabel()),themeAccentColor(theme),0xFFFFFFFF);
        reminderButton.setTextSize(15);
        reminderButton.setMinHeight(dp(52));
        reminderButton.setEnabled(hasHabits&&!allDone());
        reminderButton.setAlpha(hasHabits&&!allDone()?1f:0.55f);
        reminderButton.setOnClickListener(v->{if(hasHabits&&!allDone())chooseReminderInterval();});
        LinearLayout.LayoutParams reminderButtonParams=new LinearLayout.LayoutParams(-1,dp(52));
        reminderButtonParams.topMargin=dp(7);
        reminderPanel.addView(reminderButton,reminderButtonParams);

        status=text("",11,themeInkColor(theme),false);
        status.setGravity(Gravity.CENTER);
        status.setPadding(0,dp(6),0,0);
        reminderPanel.addView(status);
        root.addView(reminderPanel,new LinearLayout.LayoutParams(-1,-2));

        setContentView(root);
        refresh();
    }
    Button smallButton(String s){Button b=new Button(this);b.setText(s);b.setTextSize(11);b.setAllCaps(false);b.setTextColor(0xFFFFFFFF);b.setBackground(shape(0x33FFFFFF,30));return b;}
    Button actionButton(String s,int bg,int fg){Button b=new Button(this);b.setText(s);b.setTextSize(15);b.setAllCaps(false);b.setTypeface(null,1);b.setTextColor(fg);b.setBackground(shape(bg,18));return b;}
    int dp(float value){return (int)(value*getResources().getDisplayMetrics().density+0.5f);}
    String reminderButtonLabel(){
        int m=interval();
        return "Remind me in "+intervalLabel(m)+"  ·  Change";
    }
    void chooseReminderInterval(){
        String[] choices={"25 minutes","45 minutes","1 hour","90 minutes","2 hours","Custom time…"};
        new AlertDialog.Builder(this).setTitle("When should I remind you?").setItems(choices,(d,which)->{
            if(which==5){customInterval();return;}
            int[] values={25,45,60,90,120};
            prefs.edit().putInt("interval_minutes",values[which]).apply();
            if(!allDone())scheduleNext();
            buildUi();
        }).setNegativeButton("Cancel",null).show();
    }
    void refresh(){
        list.removeAllViews();
        list.setOrientation(LinearLayout.VERTICAL);
        list.setVisibility(View.VISIBLE);
        JSONArray a=tasks();
        int done=completed();
        progress.setText(done+" / "+a.length()+" complete");

        for(int i=0;i<a.length();i++){
            JSONObject task=a.optJSONObject(i);
            if(task==null)continue;
            final int index=i;
            final String name=task.optString("text","Untitled task");
            final boolean checked=task.optBoolean("done",false);
            final String emoji=task.optString("emoji",emojiFor(name));

            LinearLayout row=new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(13),dp(10),dp(12),dp(10));
            row.setBackground(shape(checked?themeDoneColor(theme):0xFFFDFEFC,dp(18)));
            row.setMinimumHeight(dp(66));
            row.setFocusable(true);
            row.setClickable(true);
            row.setContentDescription((checked?"Completed: ":"Not completed: ")+name);

            TextView mark=text(checked?"✓":"",19,0xFFFFFFFF,true);
            mark.setGravity(Gravity.CENTER);
            mark.setBackground(circle(checked?themeAccentColor(theme):0x00FFFFFF,themeAccentColor(theme)));
            LinearLayout.LayoutParams markParams=new LinearLayout.LayoutParams(dp(32),dp(32));
            markParams.rightMargin=dp(11);
            row.addView(mark,markParams);

            TextView symbol=text(emoji,21,themeInkColor(theme),false);
            LinearLayout.LayoutParams emojiParams=new LinearLayout.LayoutParams(dp(32),-2);
            emojiParams.rightMargin=dp(8);
            row.addView(symbol,emojiParams);

            TextView taskLabel=text(name,16,checked?0xFF718078:themeInkColor(theme),!checked);
            taskLabel.setGravity(Gravity.CENTER_VERTICAL);
            taskLabel.setMaxLines(2);
            taskLabel.setEllipsize(android.text.TextUtils.TruncateAt.END);
            row.addView(taskLabel,new LinearLayout.LayoutParams(0,-2,1));

            LinearLayout.LayoutParams rowParams=new LinearLayout.LayoutParams(-1,-2);
            rowParams.bottomMargin=dp(8);
            list.addView(row,rowParams);

            row.setOnClickListener(v->{
                try{
                    JSONArray fresh=tasks();
                    JSONObject t=fresh.getJSONObject(index);
                    t.put("done",!t.optBoolean("done",false));
                    saveTasks(fresh);
                }catch(Exception ignored){}
                refresh();
                if(allDone()){
                    cancelAlarm();
                    AlarmReceiver.nextMorning(this);
                }else scheduleNext();
            });
            row.setOnLongClickListener(v->{taskMenu(index);return true;});
        }

        LinearLayout addRow=new LinearLayout(this);
        addRow.setOrientation(LinearLayout.HORIZONTAL);
        addRow.setGravity(Gravity.CENTER_VERTICAL);
        addRow.setPadding(dp(12),dp(9),dp(10),dp(9));
        addRow.setBackground(shape(0x22FFFFFF,dp(18)));
        TextView plus=text("+",25,themeAccentColor(theme),false);
        plus.setGravity(Gravity.CENTER);
        addRow.addView(plus,new LinearLayout.LayoutParams(dp(34),dp(34)));
        TextView addLabel=text("Add habits",15,themeAccentColor(theme),true);
        LinearLayout.LayoutParams addLabelParams=new LinearLayout.LayoutParams(-2,-2);
        addLabelParams.leftMargin=dp(9);
        addRow.addView(addLabel,addLabelParams);
        addRow.setFocusable(true);
        addRow.setClickable(true);
        addRow.setOnClickListener(v->editTask(-1));
        LinearLayout.LayoutParams addParams=new LinearLayout.LayoutParams(-1,-2);
        addParams.topMargin=dp(2);
        list.addView(addRow,addParams);

        status.setText(tasks().length()==0?"Add your first habit to build your checklist.":(allDone()?"✓  All done. Enjoy the rest of your day.":"Next reminder: "+intervalLabel(interval())+"."));
        // Refresh the reminder button label after interval changes or task completion.
        View reminderView=root.getChildAt(root.getChildCount()-1);
        if(reminderView instanceof LinearLayout){
            LinearLayout panel=(LinearLayout)reminderView;
            if(panel.getChildCount()>1 && panel.getChildAt(1) instanceof Button){
                Button reminder=(Button)panel.getChildAt(1);
                boolean hasHabits=tasks().length()>0;
                boolean finished=allDone();
                reminder.setText(!hasHabits?"Add a habit to begin":(finished?"All tasks completed":reminderButtonLabel()));
                reminder.setEnabled(hasHabits&&!finished);
                reminder.setAlpha(hasHabits&&!finished?1f:0.55f);
            }
        }
    }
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
                theme=prefs.getInt("theme",0);root.setBackground(new ThemeBackground(theme));refresh();if(allDone()){cancelAlarm();AlarmReceiver.nextMorning(this);}else scheduleNext();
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
            int paper=theme==1?0xFFEAF3F7:theme==2?0xFFF2ECF8:theme==3?0xFFE8F0E5:0xFFF5EBDD;
            c.drawColor(paper);
            p.setStyle(Paint.Style.FILL);
            p.setColor(0x22FFFFFF);
            c.drawCircle(w*.94f,h*.10f,w*.19f,p);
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