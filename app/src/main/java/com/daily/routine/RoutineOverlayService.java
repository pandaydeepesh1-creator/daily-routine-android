package com.daily.routine;

import android.app.*;
import android.content.*;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.util.*;

public class RoutineOverlayService extends Service {
    private WindowManager wm;
    private View overlay;
    private static final String CHANNEL="routine_overlay_service";
    private static final int NOTIFICATION=2103;
    private static final String ACTION_WAIT_FOR_UNLOCK="com.daily.routine.WAIT_FOR_UNLOCK";
    private BroadcastReceiver unlockReceiver;
    private boolean waitingForUnlock=false;

    static void waitForUnlock(Context c) {
        Intent i=new Intent(c,RoutineOverlayService.class).setAction(ACTION_WAIT_FOR_UNLOCK);
        try {
            if(Build.VERSION.SDK_INT>=26)c.startForegroundService(i); else c.startService(i);
        } catch(RuntimeException blocked) {
            // UnlockReceiver remains as a fallback if Android refuses this start.
        }
    }

    static boolean launch(Context c) {
        if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(c)) {
            Intent i=new Intent(c,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            i.putExtra("request_overlay_permission",true);
            try { c.startActivity(i); } catch (RuntimeException blocked) { return false; }
            return false;
        }
        Intent i=new Intent(c,RoutineOverlayService.class);
        try {
            if(Build.VERSION.SDK_INT>=26)c.startForegroundService(i); else c.startService(i);
            return true;
        } catch (RuntimeException backgroundStartBlocked) {
            return false;
        }
    }

    @Override public void onCreate() {
        super.onCreate();
        createChannel();
        Notification n;
        if(Build.VERSION.SDK_INT>=26)n=new Notification.Builder(this,CHANNEL)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Daily Routine is active")
            .setContentText("Your checklist will appear when you unlock your phone.")
            .setOngoing(true).build();
        else n=new Notification.Builder(this).setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Daily Routine is active").setOngoing(true).build();
        startForeground(NOTIFICATION,n);
        wm=(WindowManager)getSystemService(WINDOW_SERVICE);
    }

    @Override public int onStartCommand(Intent intent,int flags,int startId) {
        RoutineState.ensureToday(this);
        RoutineState.processEndOfDay(this);
        if(RoutineState.afterDeadline(this) || RoutineState.allDone(this) || !RoutineState.activationReached(this)){stopSelf();return START_NOT_STICKY;}
        if(Build.VERSION.SDK_INT>=23 && !Settings.canDrawOverlays(this)){stopSelf();return START_NOT_STICKY;}
        android.app.KeyguardManager keyguard=(android.app.KeyguardManager)getSystemService(KEYGUARD_SERVICE);
        if(keyguard!=null && keyguard.isKeyguardLocked()) {
            waitUntilUnlocked();
            return START_NOT_STICKY;
        }
        showChecklistNow();
        return START_NOT_STICKY;
    }

    private void waitUntilUnlocked() {
        if(waitingForUnlock)return;
        waitingForUnlock=true;
        unlockReceiver=new BroadcastReceiver() {
            @Override public void onReceive(Context context,Intent intent) {
                if(!Intent.ACTION_USER_PRESENT.equals(intent.getAction()))return;
                showChecklistNow();
            }
        };
        IntentFilter filter=new IntentFilter(Intent.ACTION_USER_PRESENT);
        if(Build.VERSION.SDK_INT>=33)registerReceiver(unlockReceiver,filter,Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(unlockReceiver,filter);
    }

    private void showChecklistNow() {
        if(waitingForUnlock && unlockReceiver!=null) {
            try { unregisterReceiver(unlockReceiver); } catch(IllegalArgumentException ignored) {}
            unlockReceiver=null;
            waitingForUnlock=false;
        }
        android.app.KeyguardManager keyguard=(android.app.KeyguardManager)getSystemService(KEYGUARD_SERVICE);
        if(keyguard!=null && keyguard.isKeyguardLocked()) {
            waitUntilUnlocked();
            return;
        }
        boolean checklistWasNotVisible=overlay==null;
        showOverlay();
        if(checklistWasNotVisible && overlay!=null) {
            NotificationManager notifications=(NotificationManager)getSystemService(NOTIFICATION_SERVICE);
            if(notifications!=null)notifications.cancel(2101);
            RoutineState.preferences(this).edit()
                .putBoolean("reminder_pending_unlock",false)
                .putString("unlock_notice_day",RoutineState.todayKey())
                .apply();
            vibrateForChecklist();
        }
    }

    private void vibrateForChecklist(){
        if(!RoutineState.preferences(this).getBoolean("vibration_enabled",true))return;
        Vibrator vibrator;
        if(Build.VERSION.SDK_INT>=31){
            VibratorManager manager=(VibratorManager)getSystemService(VIBRATOR_MANAGER_SERVICE);
            vibrator=manager==null?null:manager.getDefaultVibrator();
        }else{
            vibrator=(Vibrator)getSystemService(VIBRATOR_SERVICE);
        }
        if(vibrator==null || !vibrator.hasVibrator())return;
        try{
            if(Build.VERSION.SDK_INT>=26){
                vibrator.vibrate(VibrationEffect.createWaveform(new long[]{0,180,100,180},-1));
            }else{
                vibrator.vibrate(360);
            }
        }catch(SecurityException ignored){}
    }

    private int dp(float v){return (int)(v*getResources().getDisplayMetrics().density+.5f);}
    private GradientDrawable shape(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    private int theme(){return RoutineState.preferences(this).getInt("theme",0);}
    private int paper(){int t=theme();return t==1?0xFFEAF3F7:t==2?0xFFF2ECF8:t==3?0xFFE8F0E5:0xFFF5EBDD;}
    private int ink(){int t=theme();return t==1?0xFF294B5A:t==2?0xFF514064:t==3?0xFF314A38:0xFF35483A;}
    private int accent(){int t=theme();return t==1?0xFF54899B:t==2?0xFF8B72A8:t==3?0xFF63865E:0xFF6C8A69;}
    private int card(){int t=theme();return t==1?0xFFF8FCFD:t==2?0xFFFFFCFF:t==3?0xFFF8FBF5:0xFFFFFCF5;}

    private JSONArray tasks(){return RoutineState.tasks(this);}
    private void save(JSONArray a){RoutineState.preferences(this).edit().putString("permanent_tasks",a.toString()).putString("tasks",a.toString()).apply();}
    private int doneCount(){JSONArray a=tasks();int n=0;for(int i=0;i<a.length();i++)if(a.optJSONObject(i)!=null&&a.optJSONObject(i).optBoolean("done"))n++;return n;}

    private void showOverlay(){
        if(overlay!=null)return;
        LinearLayout page=new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setGravity(Gravity.CENTER);
        page.setPadding(dp(22),dp(34),dp(22),dp(28));
        page.setBackgroundColor(paper());

        TextView eyebrow=label("A LITTLE SPACE FOR YOURSELF",11,accent(),true);
        eyebrow.setGravity(Gravity.CENTER);page.addView(eyebrow);
        TextView title=label("A calmer start,\none habit at a time.",27,ink(),false);
        title.setGravity(Gravity.CENTER);title.setPadding(0,dp(14),0,dp(22));page.addView(title);

        LinearLayout body=new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(18),dp(18),dp(18),dp(18));
        body.setBackground(shape(card(),26));
        body.setElevation(dp(4));
        TextView heading=label("YOUR DAILY CHECKLIST",13,accent(),true);
        heading.setPadding(0,0,0,dp(12));body.addView(heading);

        JSONArray a=tasks();
        for(int i=0;i<a.length();i++){
            JSONObject item=a.optJSONObject(i);if(item==null)continue;
            final int index=i;
            LinearLayout row=new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(12),dp(12),dp(12),dp(12));
            boolean checked=item.optBoolean("done",false);
            row.setBackground(shape(checked?0xFFDCE8D9:0xFFFDFEFC,18));
            TextView mark=label(checked?"✓":"",18,Color.WHITE,true);
            mark.setGravity(Gravity.CENTER);
            GradientDrawable circle=new GradientDrawable();circle.setShape(GradientDrawable.OVAL);circle.setColor(checked?accent():Color.TRANSPARENT);circle.setStroke(dp(2),accent());
            mark.setBackground(circle);
            row.addView(mark,new LinearLayout.LayoutParams(dp(32),dp(32)));
            TextView name=label(item.optString("emoji","✨")+"   "+item.optString("text","Habit"),16,ink(),!checked);
            name.setPadding(dp(12),0,0,0);
            row.addView(name,new LinearLayout.LayoutParams(0,-2,1));
            LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(-1,-2);rp.bottomMargin=dp(8);body.addView(row,rp);
            row.setOnClickListener(v->{
                if(RoutineState.afterDeadline(this))return;
                JSONArray fresh=tasks();JSONObject task=fresh.optJSONObject(index);if(task==null)return;
                try{task.put("done",!task.optBoolean("done",false));}catch(Exception ignored){}
                save(fresh);if(RoutineState.allDone(this)){AlarmReceiver.cancel(this);AlarmReceiver.nextMorning(this);}renderOverlay();
            });
        }
        JSONArray temporary=RoutineState.temporaryTasks(this);
        String today=RoutineState.todayKey();
        if(temporary.length()>0){
            TextView temporaryHeading=label("TEMPORARY TASKS",12,accent(),true);
            temporaryHeading.setPadding(0,dp(14),0,dp(10));body.addView(temporaryHeading);
            for(int i=0;i<temporary.length();i++){
                JSONObject item=temporary.optJSONObject(i);if(item==null||!today.equals(item.optString("date","")))continue;
                final int tempIndex=i;boolean tempDone=item.optBoolean("done",false);
                LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(dp(12),dp(12),dp(12),dp(12));
                row.setBackground(shape(tempDone?0xFFDCE8D9:0xFFFDFEFC,18));
                TextView mark=label(tempDone?"✓":"",18,Color.WHITE,true);mark.setGravity(Gravity.CENTER);
                GradientDrawable circle=new GradientDrawable();circle.setShape(GradientDrawable.OVAL);circle.setColor(tempDone?accent():Color.TRANSPARENT);circle.setStroke(dp(2),accent());
                mark.setBackground(circle);row.addView(mark,new LinearLayout.LayoutParams(dp(32),dp(32)));
                TextView name=label(item.optString("emoji","✨")+"   "+item.optString("text","Task"),16,ink(),!tempDone);name.setPadding(dp(12),0,0,0);
                row.addView(name,new LinearLayout.LayoutParams(0,-2,1));LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(-1,-2);rp.bottomMargin=dp(8);body.addView(row,rp);
                row.setOnClickListener(v->{if(RoutineState.afterDeadline(this))return;JSONArray fresh=RoutineState.temporaryTasks(this);JSONObject task=fresh.optJSONObject(tempIndex);if(task==null)return;try{task.put("done",!task.optBoolean("done",false));}catch(Exception ignored){}RoutineState.saveTemporaryTasks(this,fresh);if(RoutineState.allDone(this)){AlarmReceiver.cancel(this);AlarmReceiver.nextMorning(this);}renderOverlay();});
            }
        }
        TextView hint=label("Complete at least one habit to continue.",13,ink(),false);
        hint.setPadding(0,dp(8),0,dp(12));body.addView(hint);
        int minutes=RoutineState.intervalMinutes(this);
        String intervalText=minutes<60?minutes+" minutes":minutes==60?"1 hour":(minutes/60)+" hour"+(minutes/60==1?"":"s")+(minutes%60==0?"":" "+(minutes%60)+" minutes");
        int completedActivities=doneCount();
        JSONArray todayTemporary=RoutineState.temporaryTasks(this);
        String currentDay=RoutineState.todayKey();
        for(int i=0;i<todayTemporary.length();i++){
            JSONObject task=todayTemporary.optJSONObject(i);
            if(task!=null&&currentDay.equals(task.optString("date",""))&&task.optBoolean("done",false))completedActivities++;
        }
        boolean canContinue=completedActivities>0;
        LinearLayout actionRow=new LinearLayout(this);
        actionRow.setOrientation(LinearLayout.HORIZONTAL);
        actionRow.setGravity(Gravity.CENTER_VERTICAL);
        Button remind=new Button(this);
        remind.setAllCaps(false);remind.setTextColor(Color.WHITE);remind.setTextSize(15);
        remind.setBackground(shape(accent(),dp(18)));
        long reminderRemaining=RoutineState.nextReminderMillis(this)-System.currentTimeMillis();
        boolean reminderWaiting=reminderRemaining>0L&&!RoutineState.allDone(this)&&!RoutineState.afterDeadline(this);
        if(reminderWaiting){
            long seconds=(reminderRemaining+999L)/1000L;
            remind.setText(String.format(Locale.getDefault(),"Reminder in %02d:%02d",seconds/60L,seconds%60L));
        }else{
            remind.setText(RoutineState.allDone(this)?"All tasks completed · Close":"Remind me after "+intervalText);
        }
        remind.setEnabled(canContinue&&!reminderWaiting);remind.setAlpha(RoutineState.allDone(this)?0.68f:(canContinue&&!reminderWaiting?1f:.5f));
        remind.setOnClickListener(v->{
            if(!canContinue)return;
            if(RoutineState.allDone(this)){
                AlarmReceiver.cancel(this);AlarmReceiver.nextMorning(this);
                ReminderTimerService.stop(this);
            }else{
                AlarmReceiver.scheduleNextReminder(this);
                ReminderTimerService.start(this);
            }
            closeOverlay();
        });
        actionRow.addView(remind,new LinearLayout.LayoutParams(0,dp(54),1f));
        Button changeTime=new Button(this);
        changeTime.setAllCaps(false);changeTime.setText("Change");
        changeTime.setTextSize(12);changeTime.setTextColor(ink());
        changeTime.setMinWidth(0);changeTime.setPadding(dp(5),0,dp(5),0);
        changeTime.setBackground(shape(0x22FFFFFF,dp(16)));
        LinearLayout.LayoutParams changeParams=new LinearLayout.LayoutParams(dp(78),dp(46));
        changeParams.leftMargin=dp(8);
        actionRow.addView(changeTime,changeParams);
        changeTime.setOnClickListener(v->changeReminderTime());
        body.addView(actionRow,new LinearLayout.LayoutParams(-1,dp(54)));
        page.addView(body,new LinearLayout.LayoutParams(-1,-2));
        TextView footer=label("Your checklist will return at the next reminder.",12,ink(),false);
        footer.setGravity(Gravity.CENTER);footer.setPadding(0,dp(18),0,0);page.addView(footer);

        overlay=page;
        int type=Build.VERSION.SDK_INT>=26?WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY:WindowManager.LayoutParams.TYPE_PHONE;
        WindowManager.LayoutParams lp=new WindowManager.LayoutParams(-1,-1,type,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN|WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            android.graphics.PixelFormat.TRANSLUCENT);
        lp.gravity=Gravity.TOP|Gravity.START;
        try{wm.addView(overlay,lp);}catch(Exception e){overlay=null;stopSelf();}
    }

    private void changeReminderTime(){
        String[] choices={"25 minutes","45 minutes","1 hour","90 minutes","2 hours","Custom time…"};
        AlertDialog picker=new AlertDialog.Builder(this).setTitle("Change reminder time").setItems(choices,(dialog,which)->{
            if(which<5){
                int[] values={25,45,60,90,120};
                RoutineState.preferences(this).edit().putInt("interval_minutes",values[which]).apply();
                renderOverlay();
            }else{
                EditText input=new EditText(this);
                input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
                input.setSingleLine(true);
                input.setHint("Minutes (5–360)");
                input.setText(String.valueOf(RoutineState.intervalMinutes(this)));
                AlertDialog customDialog=new AlertDialog.Builder(this).setTitle("Custom reminder time")
                    .setMessage("Choose a delay between 5 and 360 minutes.")
                    .setView(input).setNegativeButton("Cancel",null)
                    .setPositiveButton("Save",(d,w)->{
                        try{
                            int value=Integer.parseInt(input.getText().toString().trim());
                            if(value<5||value>360)throw new Exception();
                            RoutineState.preferences(this).edit().putInt("interval_minutes",value).apply();
                            renderOverlay();
                        }catch(Exception e){
                            Toast.makeText(this,"Choose between 5 and 360 minutes.",Toast.LENGTH_LONG).show();
                        }
                    }).create();
                showOverlayDialog(customDialog);
            }
        }).setNegativeButton("Cancel",null).create();
        showOverlayDialog(picker);
    }

    private void showOverlayDialog(AlertDialog dialog){
        if(Build.VERSION.SDK_INT>=26 && dialog.getWindow()!=null)
            dialog.getWindow().setType(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY);
        dialog.show();
    }

    private TextView label(String s,int size,int color,boolean bold){
        TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);
        if(bold)t.setTypeface(null,1);return t;
    }
    private void renderOverlay(){if(overlay!=null){try{wm.removeView(overlay);}catch(Exception ignored){}overlay=null;}showOverlay();}
    private void closeOverlay(){
        if(overlay!=null){try{wm.removeView(overlay);}catch(Exception ignored){}overlay=null;}
        stopForeground(true);stopSelf();
    }
    private void createChannel(){
        if(Build.VERSION.SDK_INT>=26){
            NotificationManager nm=(NotificationManager)getSystemService(NOTIFICATION_SERVICE);
            if(nm.getNotificationChannel(CHANNEL)==null)
                nm.createNotificationChannel(new NotificationChannel(CHANNEL,"Checklist screen service",NotificationManager.IMPORTANCE_LOW));
        }
    }
    @Override public void onDestroy(){
        if(unlockReceiver!=null){try{unregisterReceiver(unlockReceiver);}catch(Exception ignored){}unlockReceiver=null;}
        if(overlay!=null){try{wm.removeView(overlay);}catch(Exception ignored){}overlay=null;}
        super.onDestroy();
    }
    @Override public IBinder onBind(Intent intent){return null;}
}