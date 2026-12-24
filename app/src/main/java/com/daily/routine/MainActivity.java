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
import android.content.ClipData;
import android.widget.*;
import org.json.*;
import java.text.SimpleDateFormat;
import java.util.*;

public class MainActivity extends Activity {
    SharedPreferences prefs;
    LinearLayout root, list;
    TextView status, progress, intervalLabel;
    Button reminderButton;
    private final Handler reminderUiHandler=new Handler(Looper.getMainLooper());
    private final Runnable reminderUiTick=new Runnable(){@Override public void run(){updateReminderControls();reminderUiHandler.postDelayed(this,1000L);}};
    Spinner intervalSpinner;
    int[] intervals={25,45,60,90,120,-1};
    String[] intervalNames={"25 minutes","45 minutes","1 hour","1 hour 30 minutes","2 hours","Custom…"};
    int theme=0;
    int[][] palettes={{0xFF102A43,0xFF2C5364,0xFFF3F7FB},{0xFF42275A,0xFF734B6D,0xFFFFF7FB},{0xFF134E5E,0xFF71B280,0xFFF3FBF6},{0xFF614385,0xFF516395,0xFFF7F5FF}};
    String[] themeNames={"Botanical","Sky","Lavender","Forest"};
    boolean pendingPromptShown=false;
    Calendar historyMonth=Calendar.getInstance();
    AlertDialog historyDialog;
    boolean deadlineReceiverRegistered=false;
    private final BroadcastReceiver deadlineReviewReceiver=new BroadcastReceiver(){
        @Override public void onReceive(Context context,Intent intent){
            pendingPromptShown=false;
            promptPendingTemporaryTasks();
        }
    };

    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON|WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED|WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        prefs=getSharedPreferences("routine",0);
        ensureToday(); ensureTasks(); RoutineState.processEndOfDay(this); AlarmReceiver.scheduleDayEnd(this); createChannel(); buildUi();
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
        if(afterNine()||allDone()||!activationReached()) AlarmReceiver.nextMorning(this); else AlarmReceiver.resumeReminder(this);
    }

    @Override protected void onResume(){
        super.onResume();
        if(prefs==null) return;
        if(!deadlineReceiverRegistered){
            IntentFilter filter=new IntentFilter("com.daily.routine.TEMPORARY_REVIEW");
            if(Build.VERSION.SDK_INT>=33)registerReceiver(deadlineReviewReceiver,filter,Context.RECEIVER_NOT_EXPORTED);
            else registerReceiver(deadlineReviewReceiver,filter);
            deadlineReceiverRegistered=true;
        }
        prefs.edit().putBoolean("app_foreground",true).apply();
        ensureToday(); RoutineState.processEndOfDay(this); AlarmReceiver.scheduleDayEnd(this);
        requestExactAlarmAccessIfNeeded();
        requestFullScreenIntentAccessIfNeeded();
        if(getIntent()!=null && getIntent().getBooleanExtra("show_reminder_overlay",false)){
            getIntent().removeExtra("show_reminder_overlay");
            RoutineOverlayService.launch(this);
        }
        refresh();
        reminderUiHandler.removeCallbacks(reminderUiTick);
        reminderUiHandler.post(reminderUiTick);
        promptPendingTemporaryTasks();
        if(!afterNine() && Build.VERSION.SDK_INT>=23 && Settings.canDrawOverlays(this)
            && activationReached() && !allDone()
            && !RoutineState.todayKey().equals(prefs.getString("unlock_notice_day",""))){
            RoutineOverlayService.launch(this);
            prefs.edit().putString("unlock_notice_day",RoutineState.todayKey()).apply();
        }
    }

    @Override protected void onNewIntent(Intent intent){
        super.onNewIntent(intent);
        setIntent(intent);
    }

    void requestFullScreenIntentAccessIfNeeded(){
        if(Build.VERSION.SDK_INT<34)return;
        NotificationManager manager=(NotificationManager)getSystemService(NOTIFICATION_SERVICE);
        if(manager==null || manager.canUseFullScreenIntent())return;
        if(prefs.getBoolean("full_screen_intent_prompted",false))return;
        prefs.edit().putBoolean("full_screen_intent_prompted",true).apply();
        new AlertDialog.Builder(this).setTitle("Allow full-screen reminders")
            .setMessage("To show your checklist when you are using another app, Android needs permission for Daily Routine to open its reminder screen. Please allow it on the next screen.")
            .setNegativeButton("Later",null)
            .setPositiveButton("Allow",(d,w)->{
                try{startActivity(new Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,Uri.parse("package:"+getPackageName())));}catch(Exception ignored){}
            }).show();
    }

    @Override protected void onPause(){
        reminderUiHandler.removeCallbacks(reminderUiTick);
        if(prefs!=null)prefs.edit().putBoolean("app_foreground",false).apply();
        if(deadlineReceiverRegistered){try{unregisterReceiver(deadlineReviewReceiver);}catch(Exception ignored){}deadlineReceiverRegistered=false;}
        super.onPause();
    }

    void ensureToday(){ RoutineState.ensureToday(this); }
    void ensureTasks(){
        if(!prefs.contains("permanent_tasks"))prefs.edit().putString("permanent_tasks",prefs.getString("tasks","[]")).apply();
        if(!prefs.getBoolean("starter_habits_removed_v1",false)){
            JSONArray a=tasks(),kept=new JSONArray();
            for(int i=0;i<a.length();i++){JSONObject t=a.optJSONObject(i);if(t==null)continue;String n=t.optString("text","").trim();
                boolean starter=n.equalsIgnoreCase("Drink vinegar water")||n.equalsIgnoreCase("Take my medicine before meal")||n.equalsIgnoreCase("Go for a walk");
                if(!starter)kept.put(t);
            }
            saveTasks(kept);prefs.edit().putBoolean("starter_habits_removed_v1",true).apply();
        }
    }
    void addJsonTask(JSONArray a,String name,boolean done){JSONObject o=new JSONObject();try{o.put("id",UUID.randomUUID().toString());o.put("text",name);o.put("emoji",emojiFor(name));o.put("done",done);o.put("created_on",today());a.put(o);}catch(Exception ignored){}}
    JSONArray tasks(){return RoutineState.tasks(this);}
    void saveTasks(JSONArray a){prefs.edit().putString("permanent_tasks",a.toString()).apply();}
    JSONArray temporaryTasks(){return RoutineState.temporaryTasks(this);}
    void saveTemporaryTasks(JSONArray a){RoutineState.saveTemporaryTasks(this,a);}
    String today(){return RoutineState.todayKey(this);}
    boolean afterNine(){return RoutineState.afterDeadline(this);}
    boolean allDone(){return RoutineState.allDone(this);}
    int completed(){JSONArray a=tasks();int n=0;for(int i=0;i<a.length();i++)if(a.optJSONObject(i).optBoolean("done",false))n++;return n;}
    int interval(){return RoutineState.intervalMinutes(this);}
    int activationHour(){return prefs.getInt("activation_hour",8);}
    int activationMinute(){return prefs.getInt("activation_minute",0);}
    boolean activationReached(){Calendar c=Calendar.getInstance();return c.get(Calendar.HOUR_OF_DAY)*60+c.get(Calendar.MINUTE)>=activationHour()*60+activationMinute();}
    String activationLabel(){return String.format(Locale.getDefault(),"%02d:%02d %s",((activationHour()+11)%12)+1,activationMinute(),activationHour()<12?"AM":"PM");}
    void toggleVibration(){
        boolean enabled=!prefs.getBoolean("vibration_enabled",true);
        prefs.edit().putBoolean("vibration_enabled",enabled).apply();
        Toast.makeText(this,enabled?"Checklist vibration turned on.":"Checklist vibration turned off.",Toast.LENGTH_SHORT).show();
        buildUi();
    }
    void chooseActivationTime(){Calendar c=Calendar.getInstance();new TimePickerDialog(this,(view,hour,minute)->{prefs.edit().putInt("activation_hour",hour).putInt("activation_minute",minute).apply();cancelAlarm();if(activationReached()&&!allDone())scheduleNext();else AlarmReceiver.nextMorning(this);buildUi();},activationHour(),activationMinute(),false).show();}
    void requestExactAlarmAccessIfNeeded(){
        if(Build.VERSION.SDK_INT<31||!Settings.canDrawOverlays(this))return;
        AlarmManager manager=(AlarmManager)getSystemService(ALARM_SERVICE);
        if(manager==null)return;
        if(manager.canScheduleExactAlarms()){AlarmReceiver.scheduleDayEnd(this);AlarmReceiver.resumeReminder(this);return;}
        if(prefs.getBoolean("exact_alarm_prompted",false))return;
        prefs.edit().putBoolean("exact_alarm_prompted",true).apply();
        new AlertDialog.Builder(this).setTitle("Allow on-time reminders")
            .setMessage("Android needs one extra permission to deliver reminders at their scheduled time, even when Daily Routine is closed. Without it, Android may delay reminders.")
            .setNegativeButton("Later",null)
            .setPositiveButton("Allow",(d,w)->{
                try{startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,Uri.parse("package:"+getPackageName())));}catch(Exception ignored){}
            }).show();
    }
    String deadlineLabel(){
        Calendar c=Calendar.getInstance();
        c.set(Calendar.HOUR_OF_DAY,RoutineState.deadlineHour(this));
        c.set(Calendar.MINUTE,RoutineState.deadlineMinute(this));
        return new SimpleDateFormat("h:mm a",Locale.getDefault()).format(c.getTime());
    }
    void chooseDeadlineTime(){
        new TimePickerDialog(this,(view,hour,minute)->{
            prefs.edit().putInt("deadline_hour",hour).putInt("deadline_minute",minute).apply();
            RoutineState.processEndOfDay(this);
            AlarmReceiver.scheduleDayEnd(this);
            if(afterNine()||allDone()){
                cancelAlarm();
                AlarmReceiver.nextMorning(this);
            }else{
                AlarmReceiver.resumeReminder(this);
            }
            buildUi();
        },RoutineState.deadlineHour(this),RoutineState.deadlineMinute(this),false).show();
    }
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
        TextView vibrationBtn=text("Vibration\n"+(prefs.getBoolean("vibration_enabled",true)?"ON":"OFF"),12,themeInkColor(theme),true);
        vibrationBtn.setGravity(Gravity.CENTER);
        vibrationBtn.setIncludeFontPadding(false);
        vibrationBtn.setPadding(dp(8),dp(8),dp(8),dp(8));
        vibrationBtn.setBackground(shape(0xCCFFFFFF,dp(28)));
        vibrationBtn.setMinHeight(dp(56));
        vibrationBtn.setClickable(true);
        vibrationBtn.setFocusable(true);
        vibrationBtn.setOnClickListener(v->toggleVibration());
        vibrationBtn.setContentDescription("Full-screen checklist vibration "+(prefs.getBoolean("vibration_enabled",true)?"on":"off")+". Toggle vibration.");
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
        LinearLayout.LayoutParams vibrationParams=new LinearLayout.LayoutParams(0,dp(56),1);
        vibrationParams.setMargins(dp(3),dp(5),dp(3),0);
        settings.addView(vibrationBtn,vibrationParams);
        LinearLayout.LayoutParams themeParams=new LinearLayout.LayoutParams(0,dp(56),1);
        themeParams.setMargins(dp(3),dp(5),dp(3),0);
        settings.addView(themeBtn,themeParams);
        header.addView(settings);
        TextView deadline=text("Reminders stop at  "+deadlineLabel(),12,themeInkColor(theme),true);
        deadline.setGravity(Gravity.CENTER);
        deadline.setPadding(dp(14),dp(10),dp(14),dp(10));
        deadline.setBackground(shape(0xCCFFFFFF,dp(24)));
        deadline.setClickable(true);
        deadline.setFocusable(true);
        deadline.setOnClickListener(v->chooseDeadlineTime());
        deadline.setContentDescription("Reminders stop at "+deadlineLabel()+". Change daily reminder deadline.");
        LinearLayout.LayoutParams deadlineParams=new LinearLayout.LayoutParams(-1,-2);
        deadlineParams.setMargins(dp(3),dp(7),dp(3),0);
        header.addView(deadline,deadlineParams);
        TextView historyLink=text("▤  View habit history",12,themeAccentColor(theme),true);
        historyLink.setGravity(Gravity.CENTER);historyLink.setPadding(0,dp(9),0,dp(3));
        historyLink.setOnClickListener(v->showHabitHistory());header.addView(historyLink);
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

        LinearLayout reminderActions=new LinearLayout(this);
        reminderActions.setOrientation(LinearLayout.HORIZONTAL);
        reminderActions.setGravity(Gravity.CENTER_VERTICAL);
        reminderButton=actionButton("Remind me after "+intervalLabel(interval()),themeAccentColor(theme),0xFFFFFFFF);
        reminderButton.setTextSize(14);
        reminderButton.setMinHeight(dp(52));
        reminderButton.setOnClickListener(v->handleRemindMeAfter());
        LinearLayout.LayoutParams primaryParams=new LinearLayout.LayoutParams(0,dp(52),1f);
        primaryParams.rightMargin=dp(8);
        reminderActions.addView(reminderButton,primaryParams);
        Button changeButton=actionButton("Change",themeAccentColor(theme),0xFFFFFFFF);
        changeButton.setTextSize(12);
        changeButton.setMinHeight(dp(46));
        changeButton.setOnClickListener(v->chooseReminderInterval());
        reminderActions.addView(changeButton,new LinearLayout.LayoutParams(dp(82),dp(46)));
        LinearLayout.LayoutParams reminderActionsParams=new LinearLayout.LayoutParams(-1,dp(52));
        reminderActionsParams.topMargin=dp(7);
        reminderPanel.addView(reminderActions,reminderActionsParams);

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
    int completedActivities(){
        int count=completed();
        JSONArray temporary=temporaryTasks();
        String currentDay=today();
        for(int i=0;i<temporary.length();i++){
            JSONObject task=temporary.optJSONObject(i);
            if(task!=null&&currentDay.equals(task.optString("date",""))&&task.optBoolean("done",false))count++;
        }
        return count;
    }
    void handleRemindMeAfter(){
        if(completedActivities()==0||afterNine())return;
        if(allDone()){
            cancelAlarm();
            AlarmReceiver.nextMorning(this);
        }else{
            scheduleNext();
            ReminderTimerService.start(this);
        }
        finish();
    }
    void chooseReminderInterval(){
        String[] choices={"25 minutes","45 minutes","1 hour","90 minutes","2 hours","Custom time…"};
        new AlertDialog.Builder(this).setTitle("Change reminder time").setItems(choices,(d,which)->{
            if(which==5){customInterval();return;}
            int[] values={25,45,60,90,120};
            prefs.edit().putInt("interval_minutes",values[which]).apply();
            buildUi();
        }).setNegativeButton("Cancel",null).show();
    }
    void refresh(){
        list.removeAllViews();list.setOrientation(LinearLayout.VERTICAL);list.setVisibility(View.VISIBLE);
        JSONArray habits=tasks();int done=completedActivities();int total=habits.length();JSONArray todayTemp=temporaryTasks();for(int x=0;x<todayTemp.length();x++){JSONObject item=todayTemp.optJSONObject(x);if(item!=null&&today().equals(item.optString("date","")))total++;}progress.setText(done+" / "+total+" complete");
        addSectionTitle("PERMANENT TASKS","Repeat every day");
        for(int i=0;i<habits.length();i++){JSONObject h=habits.optJSONObject(i);if(h!=null)addTaskRow(h,i,false);}
        addAddRow("Add permanent task",()->editTask(-1));
        addSectionTitle("TEMPORARY TASKS","One-time tasks for a selected date");
        JSONArray temp=temporaryTasks();String today=today();
        for(int i=0;i<temp.length();i++){JSONObject t=temp.optJSONObject(i);if(t==null)continue;
            String date=t.optString("date","");
            if(today.equals(date)||t.optBoolean("needs_decision",false))addTaskRow(t,i,true);
        }
        addAddRow("Add temporary task",()->addTemporaryTask());
        status.setText(total==0?"Add your first task to build your checklist.":(allDone()?"✓  All tasks completed for today.":"Next reminder: "+intervalLabel(interval())+"."));
        updateReminderControls();
        View reminderView=root.getChildAt(root.getChildCount()-1);
        if(reminderView instanceof LinearLayout){
            LinearLayout panel=(LinearLayout)reminderView;
            if(panel.getChildCount()>1&&panel.getChildAt(1) instanceof LinearLayout){
                LinearLayout actions=(LinearLayout)panel.getChildAt(1);
                boolean has=habits.length()>0||temp.length()>0;
                boolean canContinue=completedActivities()>0&&!afterNine();
                if(actions.getChildCount()>0&&actions.getChildAt(0) instanceof Button){
                    Button primary=(Button)actions.getChildAt(0);
                    primary.setText(afterNine()?"No more reminders today":(!has?"Add a task first":(allDone()?"All tasks completed · Close":"Remind me after "+intervalLabel(interval()))));
                    primary.setEnabled(canContinue);primary.setAlpha(allDone()?0.68f:(canContinue?1f:0.55f));
                }
                if(actions.getChildCount()>1&&actions.getChildAt(1) instanceof Button){
                    Button change=(Button)actions.getChildAt(1);
                    change.setEnabled(has&&!afterNine());change.setAlpha(has&&!afterNine()?1f:0.55f);
                }
            }
        }
    }
    void updateReminderControls(){
        if(prefs==null||reminderButton==null)return;
        long next=RoutineState.nextReminderMillis(this);
        long remaining=next-System.currentTimeMillis();
        boolean waiting=remaining>0L&&!afterNine()&&!allDone();
        if(waiting){
            long seconds=(remaining+999L)/1000L;
            long minutes=seconds/60L;
            long secs=seconds%60L;
            reminderButton.setText(String.format(Locale.getDefault(),"Reminder in %02d:%02d",minutes,secs));
            reminderButton.setEnabled(false);
            reminderButton.setAlpha(0.58f);
            if(status!=null)status.setText("Your next reminder is already scheduled.");
        }else{
            int total=tasks().length()+temporaryTasks().length();
            boolean canContinue=completedActivities()>0&&!afterNine()&&!allDone();
            reminderButton.setText(afterNine()?"No more reminders today":(allDone()?"All tasks completed · Close":(total==0?"Add a task first":"Remind me after "+intervalLabel(interval()))));
            reminderButton.setEnabled(canContinue||allDone());
            reminderButton.setAlpha(allDone()?0.68f:(canContinue?1f:0.55f));
        }
    }
    void addSectionTitle(String title,String subtitle){
        TextView h=text(title,12,themeAccentColor(theme),true);h.setPadding(dp(2),dp(17),0,dp(2));list.addView(h);
        TextView sub=text(subtitle,11,themeInkColor(theme),false);sub.setPadding(dp(2),0,0,dp(9));list.addView(sub);
    }
    void addAddRow(String label,Runnable action){
        LinearLayout row=new LinearLayout(this);row.setOrientation(0);row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(dp(12),dp(9),dp(10),dp(9));row.setBackground(shape(0x22FFFFFF,dp(18)));
        TextView plus=text("+",25,themeAccentColor(theme),false);plus.setGravity(Gravity.CENTER);row.addView(plus,new LinearLayout.LayoutParams(dp(34),dp(34)));
        TextView t=text(label,14,themeAccentColor(theme),true);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-2,-2);p.leftMargin=dp(9);row.addView(t,p);
        row.setClickable(true);row.setFocusable(true);row.setOnClickListener(v->action.run());LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(-1,-2);rp.topMargin=dp(3);list.addView(row,rp);
    }
    void addTaskRow(JSONObject task,int index,boolean temporary){
        String name=task.optString("text","Untitled task"),emoji=task.optString("emoji",emojiFor(name));boolean checked=task.optBoolean("done",false);
        LinearLayout row=new LinearLayout(this);row.setOrientation(0);row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(dp(13),dp(10),dp(12),dp(10));
        row.setBackground(shape(checked?themeDoneColor(theme):0xFFFDFEFC,dp(18)));row.setMinimumHeight(dp(62));row.setFocusable(true);row.setClickable(true);
        TextView mark=text(checked?"✓":"",19,0xFFFFFFFF,true);mark.setGravity(Gravity.CENTER);mark.setBackground(circle(checked?themeAccentColor(theme):0x00FFFFFF,themeAccentColor(theme)));
        LinearLayout.LayoutParams mp=new LinearLayout.LayoutParams(dp(32),dp(32));mp.rightMargin=dp(10);row.addView(mark,mp);
        mark.setContentDescription(checked?"Mark "+name+" incomplete":"Mark "+name+" complete");
        mark.setEnabled(!afterNine());
        mark.setAlpha(afterNine()?0.45f:1f);
        mark.setOnClickListener(v->toggleTaskCompletion(index,temporary));
        TextView symbol=text(emoji,20,themeInkColor(theme),false);LinearLayout.LayoutParams ep=new LinearLayout.LayoutParams(dp(30),-2);ep.rightMargin=dp(7);row.addView(symbol,ep);
        TextView label=text(name,15,checked?0xFF718078:themeInkColor(theme),!checked);label.setMaxLines(2);label.setEllipsize(android.text.TextUtils.TruncateAt.END);row.addView(label,new LinearLayout.LayoutParams(0,-2,1));
        if(temporary){String date=task.optString("date","");TextView when=text(task.optBoolean("needs_decision",false)?"Needs decision":(date.equals(today())?"Today":date),10,themeAccentColor(theme),true);when.setPadding(dp(5),0,0,0);row.addView(when);}
        TextView delete=text("×",21,0xFFD94B4B,true);delete.setGravity(Gravity.CENTER);delete.setBackground(oval(0x18D94B4B));delete.setContentDescription("Delete "+name);
        LinearLayout.LayoutParams deleteParams=new LinearLayout.LayoutParams(dp(30),dp(30));deleteParams.leftMargin=dp(8);row.addView(delete,deleteParams);
        delete.setOnClickListener(v->confirmDeleteTask(index,temporary,name));
        attachEditGesture(row,index,temporary);attachEditGesture(symbol,index,temporary);attachEditGesture(label,index,temporary);
        LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(-1,-2);rp.bottomMargin=dp(7);list.addView(row,rp);
        row.setOnLongClickListener(v->{
            ClipData data=ClipData.newPlainText("routine-task",(temporary?"T:":"P:")+index);
            View.DragShadowBuilder shadow=new View.DragShadowBuilder(row);
            if(Build.VERSION.SDK_INT>=24)row.startDragAndDrop(data,shadow,row,0);else row.startDrag(data,shadow,row,0);
            row.setAlpha(0.55f);return true;
        });
        row.setOnDragListener((target,event)->{
            switch(event.getAction()){
                case DragEvent.ACTION_DRAG_STARTED:return event.getClipDescription()!=null&&event.getClipDescription().hasMimeType("text/plain");
                case DragEvent.ACTION_DRAG_ENTERED:target.setScaleX(1.025f);target.setScaleY(1.025f);target.setElevation(dp(8));return true;
                case DragEvent.ACTION_DRAG_EXITED:target.setScaleX(1f);target.setScaleY(1f);target.setElevation(dp(0));return true;
                case DragEvent.ACTION_DROP:
                    try{String value=event.getClipData().getItemAt(0).getText().toString();String[] parts=value.split(":");boolean sourceTemp="T".equals(parts[0]);int source=Integer.parseInt(parts[1]);if(sourceTemp==temporary)reorderTask(source,index,temporary);}catch(Exception ignored){}
                    return true;
                case DragEvent.ACTION_DRAG_ENDED:target.setScaleX(1f);target.setScaleY(1f);target.setElevation(dp(0));target.setAlpha(1f);return true;
            }
            return true;
        });
    }
    void toggleTaskCompletion(int index,boolean temporary){
        if(afterNine())return;
        if(temporary){
            JSONArray a=temporaryTasks();JSONObject t=a.optJSONObject(index);if(t==null)return;
            try{t.put("done",!t.optBoolean("done",false));}catch(Exception ignored){}
            saveTemporaryTasks(a);
        }else{
            JSONArray a=tasks();JSONObject t=a.optJSONObject(index);if(t==null)return;
            try{t.put("done",!t.optBoolean("done",false));}catch(Exception ignored){}
            saveTasks(a);
        }
        refresh();if(allDone())cancelAlarm();
    }
    void attachEditGesture(View view,int index,boolean temporary){
        GestureDetector detector=new GestureDetector(this,new GestureDetector.SimpleOnGestureListener(){
            @Override public boolean onDoubleTap(MotionEvent e){if(temporary)editTemporaryTask(index);else editTask(index);return true;}
        });
        view.setOnTouchListener((v,event)->{detector.onTouchEvent(event);return false;});
    }
    void confirmDeleteTask(int index,boolean temporary,String name){
        new AlertDialog.Builder(this).setMessage("Delete “"+name+"”?")
            .setNegativeButton("Cancel",null).setPositiveButton("Delete",(d,w)->{
                if(temporary){JSONArray a=temporaryTasks();if(index>=0&&index<a.length()){a.remove(index);saveTemporaryTasks(a);}}
                else{JSONArray a=tasks();if(index>=0&&index<a.length()){a.remove(index);saveTasks(a);}}
                refresh();if(allDone()){cancelAlarm();AlarmReceiver.nextMorning(this);}else if(!afterNine())scheduleNext();
            }).show();
    }
    void reorderTask(int source,int target,boolean temporary){
        if(source==target)return;
        JSONArray a=temporary?temporaryTasks():tasks();
        if(source<0||target<0||source>=a.length()||target>=a.length())return;
        JSONObject moving=a.optJSONObject(source),destination=a.optJSONObject(target);
        if(moving==null||destination==null)return;
        if(temporary&&!moving.optString("date","").equals(destination.optString("date","")))return;
        try{
            a.remove(source);
            JSONArray reordered=new JSONArray();
            for(int i=0;i<a.length()+1;i++){
                if(i==target)reordered.put(moving);
                if(i<a.length())reordered.put(a.opt(i));
            }
            if(temporary)saveTemporaryTasks(reordered);else saveTasks(reordered);
        }catch(Exception ignored){return;}
        refresh();
    }
    void addTemporaryTask(){
        LinearLayout fields=new LinearLayout(this);fields.setOrientation(1);fields.setPadding(22,8,22,0);
        EditText input=new EditText(this);input.setSingleLine(true);input.setHint("What needs to be done?");
        EditText emoji=new EditText(this);emoji.setSingleLine(true);emoji.setHint("Emoji  ·  e.g. 🛒  📄  🌿");emoji.setTextSize(18);
        fields.addView(input);fields.addView(emoji);
        Calendar chosen=Calendar.getInstance();TextView dateButton=text("Date: "+new SimpleDateFormat("EEE, d MMM yyyy",Locale.getDefault()).format(chosen.getTime()),15,themeAccentColor(theme),true);
        dateButton.setPadding(0,dp(10),0,dp(10));dateButton.setOnClickListener(v->{DatePickerDialog picker=new DatePickerDialog(this,(view,y,mo,d)->{chosen.set(y,mo,d);dateButton.setText("Date: "+new SimpleDateFormat("EEE, d MMM yyyy",Locale.getDefault()).format(chosen.getTime()));},chosen.get(Calendar.YEAR),chosen.get(Calendar.MONTH),chosen.get(Calendar.DAY_OF_MONTH));picker.getDatePicker().setMinDate(System.currentTimeMillis()-1000L);picker.show();});
        fields.addView(dateButton);
        new AlertDialog.Builder(this).setTitle("Add temporary task").setView(fields).setNegativeButton("Cancel",null).setPositiveButton("Add",(d,w)->{
            String value=input.getText().toString().trim();if(value.isEmpty())return;String symbol=emoji.getText().toString().trim();if(symbol.isEmpty())symbol=emojiFor(value);
            JSONArray a=temporaryTasks();JSONObject t=new JSONObject();try{t.put("id",UUID.randomUUID().toString());t.put("text",value);t.put("emoji",symbol);t.put("done",false);t.put("date",new SimpleDateFormat("yyyyMMdd",Locale.US).format(chosen.getTime()));String scheduled=new SimpleDateFormat("yyyyMMdd",Locale.US).format(chosen.getTime());t.put("needs_decision",afterNine()&&scheduled.compareTo(today())<=0);a.put(t);}catch(Exception ignored){}
            saveTemporaryTasks(a);refresh();promptPendingTemporaryTasks();
        }).show();
    }
    void temporaryTaskMenu(int index){
        new AlertDialog.Builder(this).setTitle("Temporary task priority and options")
            .setItems(new String[]{"Move up  ↑","Move down  ↓","Edit / change date","Delete task"},(d,w)->{
                if(w==0)moveTemporaryTask(index,-1);
                else if(w==1)moveTemporaryTask(index,1);
                else if(w==2)editTemporaryTask(index);
                else new AlertDialog.Builder(this).setMessage("Delete this temporary task?").setNegativeButton("Keep",null).setPositiveButton("Delete",(x,y)->{JSONArray a=temporaryTasks();a.remove(index);saveTemporaryTasks(a);refresh();}).show();
            }).show();
    }
    void editTemporaryTask(int index){
        JSONArray a=temporaryTasks();JSONObject old=a.optJSONObject(index);if(old==null)return;
        LinearLayout fields=new LinearLayout(this);fields.setOrientation(1);fields.setPadding(22,8,22,0);
        EditText name=new EditText(this);name.setSingleLine(true);name.setText(old.optString("text"));EditText emoji=new EditText(this);emoji.setSingleLine(true);emoji.setText(old.optString("emoji","✨"));
        Calendar chosen=Calendar.getInstance();try{chosen.setTime(new SimpleDateFormat("yyyyMMdd",Locale.US).parse(old.optString("date",today())));}catch(Exception ignored){}
        TextView date=text("Date: "+new SimpleDateFormat("EEE, d MMM yyyy",Locale.getDefault()).format(chosen.getTime()),15,themeAccentColor(theme),true);date.setPadding(0,dp(10),0,dp(10));
        date.setOnClickListener(v->{DatePickerDialog picker=new DatePickerDialog(this,(view,y,mo,d)->{chosen.set(y,mo,d);date.setText("Date: "+new SimpleDateFormat("EEE, d MMM yyyy",Locale.getDefault()).format(chosen.getTime()));},chosen.get(Calendar.YEAR),chosen.get(Calendar.MONTH),chosen.get(Calendar.DAY_OF_MONTH));picker.getDatePicker().setMinDate(System.currentTimeMillis()-1000L);picker.show();});
        fields.addView(name);fields.addView(emoji);fields.addView(date);
        new AlertDialog.Builder(this).setTitle("Edit temporary task").setView(fields).setNegativeButton("Cancel",null).setPositiveButton("Save",(d,w)->{try{old.put("text",name.getText().toString().trim());old.put("emoji",emoji.getText().toString().trim().isEmpty()?emojiFor(name.getText().toString()):emoji.getText().toString().trim());old.put("date",new SimpleDateFormat("yyyyMMdd",Locale.US).format(chosen.getTime()));old.put("needs_decision",false);old.put("done",false);}catch(Exception ignored){}saveTemporaryTasks(a);refresh();}).show();
    }
    void promptPendingTemporaryTasks(){
        if(pendingPromptShown)return;JSONArray a=temporaryTasks();
        for(int i=0;i<a.length();i++){JSONObject t=a.optJSONObject(i);if(t!=null&&t.optBoolean("needs_decision",false)&&!t.optBoolean("done",false)){pendingPromptShown=true;final String id=t.optString("id");new AlertDialog.Builder(this).setTitle("Temporary task not completed").setMessage("“"+t.optString("text")+"” was not completed. What would you like to do?").setNegativeButton("Delete task",(d,w)->resolveTemporary(id,false,null)).setPositiveButton("Schedule for a date",(d,w)->chooseRescheduleDate(id)).setOnCancelListener(d->resolveTemporary(id,false,null)).show();return;}}
    }
    void chooseRescheduleDate(String id){
        Calendar c=Calendar.getInstance();DatePickerDialog picker=new DatePickerDialog(this,(view,y,mo,d)->{Calendar selected=Calendar.getInstance();selected.set(y,mo,d);resolveTemporary(id,true,new SimpleDateFormat("yyyyMMdd",Locale.US).format(selected.getTime()));},c.get(Calendar.YEAR),c.get(Calendar.MONTH),c.get(Calendar.DAY_OF_MONTH));
        picker.getDatePicker().setMinDate(System.currentTimeMillis()-1000L);picker.setOnCancelListener(d->resolveTemporary(id,false,null));picker.show();
    }
    void resolveTemporary(String id,boolean reschedule,String date){
        JSONArray a=temporaryTasks(),kept=new JSONArray();for(int i=0;i<a.length();i++){JSONObject t=a.optJSONObject(i);if(t==null)continue;if(id.equals(t.optString("id"))){if(reschedule)try{t.put("date",date);t.put("done",false);t.put("needs_decision",false);}catch(Exception ignored){}else continue;}kept.put(t);}
        saveTemporaryTasks(kept);pendingPromptShown=false;refresh();promptPendingTemporaryTasks();
    }
    JSONArray historyRecords(){
        try{return new JSONArray(prefs.getString("habit_history","[]"));}catch(Exception e){return new JSONArray();}
    }
    JSONObject historyForDate(String date){
        JSONArray records=historyRecords();
        for(int i=0;i<records.length();i++){JSONObject r=records.optJSONObject(i);if(r!=null&&date.equals(r.optString("date","")))return r;}
        return null;
    }
    void showHabitHistory(){
        historyMonth=Calendar.getInstance();
        showHistoryCalendar();
    }
    void showHistoryCalendar(){
        LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);panel.setPadding(dp(12),dp(6),dp(12),dp(4));
        LinearLayout monthBar=new LinearLayout(this);monthBar.setGravity(Gravity.CENTER);
        TextView previous=text("‹",30,themeAccentColor(theme),true);previous.setGravity(Gravity.CENTER);previous.setPadding(dp(14),0,dp(14),0);
        TextView month=text(new SimpleDateFormat("MMMM yyyy",Locale.getDefault()).format(historyMonth.getTime()),18,themeInkColor(theme),true);month.setGravity(Gravity.CENTER);
        TextView next=text("›",30,themeAccentColor(theme),true);next.setGravity(Gravity.CENTER);next.setPadding(dp(14),0,dp(14),0);
        monthBar.addView(previous);monthBar.addView(month,new LinearLayout.LayoutParams(0,-2,1));monthBar.addView(next);panel.addView(monthBar);
        previous.setOnClickListener(v->{historyMonth.add(Calendar.MONTH,-1);if(historyDialog!=null)historyDialog.dismiss();showHistoryCalendar();});
        next.setOnClickListener(v->{historyMonth.add(Calendar.MONTH,1);if(historyDialog!=null)historyDialog.dismiss();showHistoryCalendar();});
        LinearLayout weekdays=new LinearLayout(this);String[] labels={"S","M","T","W","T","F","S"};
        for(String day:labels){TextView cell=text(day,12,themeAccentColor(theme),true);cell.setGravity(Gravity.CENTER);weekdays.addView(cell,new LinearLayout.LayoutParams(0,dp(32),1));}panel.addView(weekdays);
        Calendar monthStart=(Calendar)historyMonth.clone();monthStart.set(Calendar.DAY_OF_MONTH,1);
        int offset=monthStart.get(Calendar.DAY_OF_WEEK)-Calendar.SUNDAY;
        int days=monthStart.getActualMaximum(Calendar.DAY_OF_MONTH);
        int cells=((offset+days+6)/7)*7;
        LinearLayout week=null;
        for(int i=0;i<cells;i++){
            if(i%7==0){week=new LinearLayout(this);week.setGravity(Gravity.CENTER);panel.addView(week,new LinearLayout.LayoutParams(-1,dp(43)));}
            LinearLayout dayCell=new LinearLayout(this);dayCell.setOrientation(LinearLayout.VERTICAL);dayCell.setGravity(Gravity.CENTER);dayCell.setBackground(shape(0x00FFFFFF,dp(12)));
            LinearLayout.LayoutParams cellParams=new LinearLayout.LayoutParams(0,dp(39),1);cellParams.setMargins(dp(1),dp(1),dp(1),dp(1));
            int dayNumber=i-offset+1;
            if(dayNumber>=1&&dayNumber<=days){
                Calendar date=(Calendar)monthStart.clone();date.set(Calendar.DAY_OF_MONTH,dayNumber);
                String key=new SimpleDateFormat("yyyyMMdd",Locale.US).format(date.getTime());
                JSONObject record=historyForDate(key);
                TextView dateNumber=text(String.valueOf(dayNumber),13,themeInkColor(theme),true);dateNumber.setGravity(Gravity.CENTER);
                dayCell.addView(dateNumber);
                if(record!=null){
                    JSONArray entries=record.optJSONArray("habits");int completed=0,missed=0;
                    if(entries!=null)for(int j=0;j<entries.length();j++){JSONObject e=entries.optJSONObject(j);if(e==null)continue;if("completed".equals(e.optString("status")))completed++;else missed++;}
                    if(completed>0||missed>0){
                        String mark=completed>0&&missed==0?"●":completed>0?"●":"×";
                        int markColor=completed>0&&missed==0?0xFF2E9B59:completed>0?0xFFE0A323:0xFFD94A4A;
                        TextView indicator=text(mark,7,markColor,true);indicator.setGravity(Gravity.CENTER);dayCell.addView(indicator);
                    }
                }else if(key.equals(today())){
                    dayCell.setBackground(shape(0x22FFFFFF,dp(10)));
                }
                dayCell.setOnClickListener(v->showHistoryDay(key));
            }
            week.addView(dayCell,cellParams);
        }
        LinearLayout legend=new LinearLayout(this);legend.setGravity(Gravity.CENTER);legend.setPadding(0,dp(8),0,dp(8));
        addCalendarLegendItem(legend,"●","Completed",0xFF2E9B59);
        addCalendarLegendItem(legend,"×","Not completed",0xFFD94A4A);
        addCalendarLegendItem(legend,"●","Partial",0xFFE0A323);
        panel.addView(legend,new LinearLayout.LayoutParams(-1,-2));
        Button summary=actionButton("Monthly Summary",themeAccentColor(theme),0xFFFFFFFF);summary.setTextSize(14);summary.setMinHeight(dp(46));summary.setOnClickListener(v->showMonthlySummary());panel.addView(summary,new LinearLayout.LayoutParams(-1,dp(46)));
        historyDialog=new AlertDialog.Builder(this).setTitle("Habit history").setView(panel).setPositiveButton("Close",null).create();historyDialog.show();
    }
    void addCalendarLegendItem(LinearLayout parent,String symbol,String label,int color){
        LinearLayout item=new LinearLayout(this);item.setGravity(Gravity.CENTER);item.setPadding(dp(4),0,dp(4),0);
        TextView mark=text(symbol,13,color,true);item.addView(mark);
        TextView meaning=text(label,10,themeInkColor(theme),false);meaning.setPadding(dp(3),0,0,0);item.addView(meaning);
        parent.addView(item,new LinearLayout.LayoutParams(0,-2,1));
    }
    // Daily history lists all permanent habits and distinguishes later additions from missing records.
    void showHistoryDay(String day){
        JSONObject record=historyForDate(day);
        String dateLabel=day;
        try{Date parsed=new SimpleDateFormat("yyyyMMdd",Locale.US).parse(day);dateLabel=new SimpleDateFormat("EEEE, d MMMM yyyy",Locale.getDefault()).format(parsed);}catch(Exception ignored){}
        ScrollView scroll=new ScrollView(this);
        LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);panel.setPadding(dp(10),dp(8),dp(10),dp(8));scroll.addView(panel);
        TextView date=text(dateLabel,15,themeInkColor(theme),true);date.setGravity(Gravity.CENTER);date.setPadding(0,dp(4),0,dp(12));panel.addView(date);
        LinearLayout table=new LinearLayout(this);table.setOrientation(LinearLayout.VERTICAL);table.setBackground(shape(0xCCFFFFFF,dp(12)));table.setPadding(dp(5),dp(4),dp(5),dp(4));
        addDailyDetailsRow(table,"Habit","Status",true);
        java.util.LinkedHashMap<String,JSONObject> saved=new java.util.LinkedHashMap<>();
        if(record!=null){
            JSONArray entries=record.optJSONArray("habits");
            if(entries!=null)for(int i=0;i<entries.length();i++){
                JSONObject item=entries.optJSONObject(i);if(item==null||"temporary".equals(item.optString("kind","permanent")))continue;
                String key=item.optString("id",item.optString("text","Habit"));
                saved.put(key,item);
            }
        }
        java.util.LinkedHashMap<String,JSONObject> displayed=new java.util.LinkedHashMap<>();
        JSONArray current=tasks();
        for(int i=0;i<current.length();i++){
            JSONObject habit=current.optJSONObject(i);if(habit==null)continue;
            String key=habit.optString("id",habit.optString("text","Habit"));
            displayed.put(key,habit);
        }
        // Retain deleted permanent habits on dates where their historical record exists.
        for(java.util.Map.Entry<String,JSONObject> entry:saved.entrySet())if(!displayed.containsKey(entry.getKey()))displayed.put(entry.getKey(),entry.getValue());
        boolean hasRows=false;
        for(java.util.Map.Entry<String,JSONObject> entry:displayed.entrySet()){
            String key=entry.getKey();JSONObject habit=entry.getValue();JSONObject savedItem=saved.get(key);
            String habitName=habit.optString("text","Habit");
            String statusValue;
            if(savedItem!=null){
                statusValue="completed".equals(savedItem.optString("status",""))?"Completed":"Missed";
            }else if(day.equals(today())&&record==null){
                statusValue=habit.optBoolean("done",false)?"Completed":"Not completed yet";
            }else{
                String createdOn=habit.optString("created_on","");
                statusValue=!createdOn.isEmpty()&&createdOn.compareTo(day)>0?"Not applicable":"Not recorded";
            }
            addDailyDetailsRow(table,habitName,statusValue,false);hasRows=true;
        }
        if(hasRows)panel.addView(table);
        else{
            TextView empty=text("No permanent habits were available for this date.",12,themeInkColor(theme),false);
            empty.setGravity(Gravity.CENTER);empty.setPadding(dp(8),dp(12),dp(8),dp(12));panel.addView(empty);
        }
        new AlertDialog.Builder(this).setTitle("Daily details").setView(scroll).setPositiveButton("Close",null).show();
    }
    void addDailyDetailsRow(LinearLayout table,String habit,String statusValue,boolean header){
        LinearLayout row=new LinearLayout(this);row.setOrientation(LinearLayout.HORIZONTAL);row.setGravity(Gravity.CENTER_VERTICAL);
        if(header)row.setBackground(shape(0xFFECEFEA,dp(8)));
        TextView name=text(habit,header?11:12,themeInkColor(theme),header);
        TextView statusText=text(statusValue,header?11:12,
            header?themeInkColor(theme):("Completed".equals(statusValue)?0xFF267A43:("Missed".equals(statusValue)?0xFFC33E38:themeInkColor(theme))),true);
        name.setGravity(Gravity.CENTER_VERTICAL);statusText.setGravity(Gravity.CENTER);
        name.setPadding(dp(8),dp(10),dp(5),dp(10));statusText.setPadding(dp(5),dp(10),dp(8),dp(10));
        row.addView(name,new LinearLayout.LayoutParams(0,-2,2.2f));
        row.addView(statusText,new LinearLayout.LayoutParams(0,-2,1.0f));
        table.addView(row);
        if(!header){View line=new View(this);line.setBackgroundColor(0x18000000);table.addView(line,new LinearLayout.LayoutParams(-1,dp(1)));}
    }
    // Monthly totals count permanent habits only; every current permanent habit is listed, including zero-activity habits.
    void showMonthlySummary(){
        String monthKey=new SimpleDateFormat("yyyyMM",Locale.US).format(historyMonth.getTime());
        java.util.LinkedHashMap<String,int[]> permanent=new java.util.LinkedHashMap<>();
        JSONArray currentHabits=tasks();
        for(int i=0;i<currentHabits.length();i++){
            JSONObject habit=currentHabits.optJSONObject(i);if(habit==null)continue;
            String name=habit.optString("text","Habit");String id=habit.optString("id",name);
            permanent.put(id+"|"+name,new int[2]);
        }
        JSONArray records=historyRecords();int totalDone=0,totalMissed=0,daysRecorded=0;
        for(int i=0;i<records.length();i++){
            JSONObject record=records.optJSONObject(i);if(record==null||!record.optString("date","").startsWith(monthKey))continue;
            daysRecorded++;JSONArray entries=record.optJSONArray("habits");if(entries==null)continue;
            for(int j=0;j<entries.length();j++){
                JSONObject item=entries.optJSONObject(j);if(item==null||"temporary".equals(item.optString("kind","permanent")))continue;
                String name=item.optString("text","Habit");String id=item.optString("id",name);
                int[] counts=permanent.get(id+"|"+name);if(counts==null){counts=new int[2];permanent.put(id+"|"+name,counts);}
                if("completed".equals(item.optString("status"))){counts[0]++;totalDone++;}else{counts[1]++;totalMissed++;}
            }
        }
        int total=totalDone+totalMissed;int percent=total==0?0:Math.round(totalDone*100f/total);
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(false);
        LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);panel.setPadding(dp(14),dp(8),dp(14),dp(14));scroll.addView(panel);
        TextView monthTitle=text(new SimpleDateFormat("MMMM yyyy",Locale.getDefault()).format(historyMonth.getTime()),18,themeInkColor(theme),true);
        monthTitle.setGravity(Gravity.CENTER);monthTitle.setPadding(0,dp(4),0,dp(12));panel.addView(monthTitle);
        LinearLayout metrics=new LinearLayout(this);metrics.setOrientation(LinearLayout.HORIZONTAL);metrics.setGravity(Gravity.CENTER);
        addSummaryMetric(metrics,"COMPLETED",String.valueOf(totalDone),0xFFE5F3E8,0xFF267A43);
        addSummaryMetric(metrics,"MISSED",String.valueOf(totalMissed),0xFFFBE9E7,0xFFC33E38);
        addSummaryMetric(metrics,"SUCCESS",percent+"%",0xFFFFF3D8,0xFF946515);
        panel.addView(metrics,new LinearLayout.LayoutParams(-1,-2));
        TextView days=text(daysRecorded+" days with saved records  ·  "+total+" permanent-habit records",11,themeInkColor(theme),false);
        days.setGravity(Gravity.CENTER);days.setPadding(0,dp(10),0,dp(14));panel.addView(days);
        addSummaryTable(panel,"PERMANENT HABITS",permanent);
        new AlertDialog.Builder(this).setTitle("Monthly Summary").setView(scroll).setPositiveButton("Close",null).show();
    }
    void addSummaryMetric(LinearLayout parent,String label,String value,int background,int ink){
        LinearLayout card=new LinearLayout(this);card.setOrientation(LinearLayout.VERTICAL);card.setGravity(Gravity.CENTER);
        card.setPadding(dp(4),dp(10),dp(4),dp(10));card.setBackground(shape(background,dp(14)));
        TextView number=text(value,19,ink,true);number.setGravity(Gravity.CENTER);card.addView(number);
        TextView caption=text(label,9,ink,true);caption.setGravity(Gravity.CENTER);caption.setPadding(0,dp(3),0,0);card.addView(caption);
        LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(0,-2,1);params.setMargins(dp(3),0,dp(3),0);parent.addView(card,params);
    }
    void addSummaryTable(LinearLayout parent,String heading,java.util.LinkedHashMap<String,int[]> data){
        TextView title=text(heading,12,themeAccentColor(theme),true);title.setPadding(dp(2),dp(12),0,dp(7));parent.addView(title);
        LinearLayout table=new LinearLayout(this);table.setOrientation(LinearLayout.VERTICAL);table.setBackground(shape(0xCCFFFFFF,dp(12)));table.setPadding(dp(5),dp(4),dp(5),dp(4));
        addSummaryTableRow(table,"Habit","Done","Missed","Rate",true);
        if(data.isEmpty()){
            TextView empty=text("No saved records",12,themeInkColor(theme),false);empty.setPadding(dp(8),dp(10),dp(8),dp(10));table.addView(empty);
        }else{
            for(java.util.Map.Entry<String,int[]> entry:data.entrySet()){
                String name=entry.getKey().substring(entry.getKey().indexOf('|')+1);int[] counts=entry.getValue();int n=counts[0]+counts[1];
                addSummaryTableRow(table,name,String.valueOf(counts[0]),String.valueOf(counts[1]),(n==0?0:Math.round(counts[0]*100f/n))+"%",false);
            }
        }
        parent.addView(table);
    }
    void addSummaryTableRow(LinearLayout table,String habit,String done,String missed,String rate,boolean header){
        LinearLayout row=new LinearLayout(this);row.setOrientation(LinearLayout.HORIZONTAL);row.setGravity(Gravity.CENTER_VERTICAL);
        if(header)row.setBackground(shape(0xFFECEFEA,dp(8)));
        TextView a=text(habit,header?10:11,themeInkColor(theme),header);TextView b=text(done,11,0xFF267A43,true);
        TextView c=text(missed,11,0xFFC33E38,true);TextView d=text(rate,11,themeInkColor(theme),true);
        TextView[] cells={a,b,c,d};float[] weights={2.25f,0.8f,0.9f,0.9f};
        for(int i=0;i<cells.length;i++){
            cells[i].setGravity(i==0?Gravity.CENTER_VERTICAL:Gravity.CENTER);cells[i].setPadding(dp(4),dp(9),dp(4),dp(9));
            row.addView(cells[i],new LinearLayout.LayoutParams(0,-2,weights[i]));
        }
        table.addView(row);
        if(!header){View line=new View(this);line.setBackgroundColor(0x18000000);table.addView(line,new LinearLayout.LayoutParams(-1,dp(1)));}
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
            saveTasks(a);refresh();if(!afterNine()&&!allDone())scheduleNext();
        }).show();
    }
    void movePermanentTask(int index,int offset){
        JSONArray a=tasks();int target=index+offset;
        if(index<0||index>=a.length()||target<0||target>=a.length())return;
        JSONObject current=a.optJSONObject(index),other=a.optJSONObject(target);
        if(current==null||other==null)return;
        try{a.put(index,other);a.put(target,current);}catch(JSONException ignored){return;}saveTasks(a);refresh();
    }
    void moveTemporaryTask(int index,int offset){
        JSONArray a=temporaryTasks();JSONObject current=a.optJSONObject(index);if(current==null)return;
        String date=current.optString("date","");int target=-1;
        if(offset<0){for(int i=index-1;i>=0;i--){JSONObject item=a.optJSONObject(i);if(item!=null&&date.equals(item.optString("date",""))){target=i;break;}}}
        else{for(int i=index+1;i<a.length();i++){JSONObject item=a.optJSONObject(i);if(item!=null&&date.equals(item.optString("date",""))){target=i;break;}}}
        if(target<0)return;JSONObject other=a.optJSONObject(target);if(other==null)return;
        try{a.put(index,other);a.put(target,current);}catch(JSONException ignored){return;}saveTemporaryTasks(a);refresh();
    }
    void taskMenu(int index){
        new AlertDialog.Builder(this).setTitle("Task priority and options")
            .setItems(new String[]{"Move up  ↑","Move down  ↓","Edit task","Delete task"},(d,which)->{
                if(which==0)movePermanentTask(index,-1);
                else if(which==1)movePermanentTask(index,1);
                else if(which==2)editTask(index);
                else new AlertDialog.Builder(this).setMessage("Delete this task?").setNegativeButton("Keep",null).setPositiveButton("Delete",(x,y)->{JSONArray a=tasks();a.remove(index);saveTasks(a);refresh();if(allDone()){cancelAlarm();AlarmReceiver.nextMorning(this);}else scheduleNext();}).show();
            }).show();
    }
    void customInterval(){
        EditText e=new EditText(this);e.setInputType(2);e.setSingleLine(true);e.setHint("Minutes (5–360)");e.setText(String.valueOf(interval()));
        new AlertDialog.Builder(this).setTitle("Choose your own reminder").setMessage("Enter how many minutes should pass before the next gentle reminder.").setView(e).setNegativeButton("Cancel",null).setPositiveButton("Save",(d,w)->{try{int n=Integer.parseInt(e.getText().toString());if(n<5||n>360)throw new Exception();prefs.edit().putInt("interval_minutes",n).apply();buildUi();}catch(Exception ex){Toast.makeText(this,"Choose between 5 and 360 minutes.",Toast.LENGTH_LONG).show();}}).show();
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
                JSONObject backup=new JSONObject();backup.put("format","daily-routine-backup-v1");backup.put("day",prefs.getString("day",""));backup.put("tasks",tasks());backup.put("temporary_tasks",temporaryTasks());backup.put("habit_history",new JSONArray(prefs.getString("habit_history","[]")));backup.put("interval_minutes",interval());backup.put("theme",theme);
                try(java.io.OutputStream out=getContentResolver().openOutputStream(data.getData())){out.write(backup.toString(2).getBytes(java.nio.charset.StandardCharsets.UTF_8));}
                Toast.makeText(this,"Backup saved.",Toast.LENGTH_LONG).show();
            } else if(requestCode==42){
                StringBuilder raw=new StringBuilder();try(java.io.InputStream in=getContentResolver().openInputStream(data.getData());java.io.BufferedReader r=new java.io.BufferedReader(new java.io.InputStreamReader(in,java.nio.charset.StandardCharsets.UTF_8))){String line;while((line=r.readLine())!=null)raw.append(line);}
                JSONObject backup=new JSONObject(raw.toString());if(!"daily-routine-backup-v1".equals(backup.optString("format")))throw new Exception("Unsupported backup file");
                JSONArray restored=backup.getJSONArray("tasks");for(int n=0;n<restored.length();n++){JSONObject t=restored.getJSONObject(n);if(!t.has("text"))throw new Exception("Invalid task data");if(!t.has("id"))t.put("id",UUID.randomUUID().toString());}
                prefs.edit().putString("permanent_tasks",restored.toString()).putString("temporary_tasks",backup.optJSONArray("temporary_tasks")==null?"[]":backup.optJSONArray("temporary_tasks").toString()).putString("habit_history",backup.optJSONArray("habit_history")==null?"[]":backup.optJSONArray("habit_history").toString()).putInt("interval_minutes",Math.max(5,Math.min(360,backup.optInt("interval_minutes",60)))).putInt("theme",Math.max(0,Math.min(3,backup.optInt("theme",0)))).apply();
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