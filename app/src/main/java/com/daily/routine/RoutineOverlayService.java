package com.daily.routine;

import android.app.*;
import android.content.*;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.IBinder;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.util.*;

public class RoutineOverlayService extends Service {
    private WindowManager wm;
    private View overlay;
    private static final String CHANNEL="routine_overlay_service";
    private static final int NOTIFICATION=2101;

    static void launch(Context c) {
        if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(c)) {
            Intent i=new Intent(c,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            i.putExtra("request_overlay_permission",true);
            c.startActivity(i);
            return;
        }
        Intent i=new Intent(c,RoutineOverlayService.class);
        if(Build.VERSION.SDK_INT>=26)c.startForegroundService(i); else c.startService(i);
    }

    @Override public void onCreate() {
        super.onCreate();
        createChannel();
        Notification n;
        if(Build.VERSION.SDK_INT>=26)n=new Notification.Builder(this,CHANNEL)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Daily Routine is active")
            .setContentText("Your checklist is waiting.")
            .setOngoing(true).build();
        else n=new Notification.Builder(this).setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Daily Routine is active").setOngoing(true).build();
        startForeground(NOTIFICATION,n);
        wm=(WindowManager)getSystemService(WINDOW_SERVICE);
    }

    @Override public int onStartCommand(Intent intent,int flags,int startId) {
        RoutineState.ensureToday(this);
        RoutineState.processEndOfDay(this);
        if(RoutineState.afterNine() || RoutineState.allDone(this) || !RoutineState.activationReached(this)){stopSelf();return START_NOT_STICKY;}
        if(Build.VERSION.SDK_INT>=23 && !Settings.canDrawOverlays(this)){stopSelf();return START_NOT_STICKY;}
        showOverlay();
        return START_NOT_STICKY;
    }

    private int dp(float v){return (int)(v*getResources().getDisplayMetrics().density+.5f);}
    private GradientDrawable shape(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    private int theme(){return RoutineState.preferences(this).getInt("theme",0);}
    private int paper(){int t=theme();return t==1?0xFFEAF3F7:t==2?0xFFF2ECF8:t==3?0xFFE8F0E5:0xFFF5EBDD;}
    private int ink(){int t=theme();return t==1?0xFF294B5A:t==2?0xFF514064:t==3?0xFF314A38:0xFF35483A;}
    private int accent(){int t=theme();return t==1?0xFF54899B:t==2?0xFF8B72A8:t==3?0xFF63865E:0xFF6C8A69;}
    private int card(){int t=theme();return t==1?0xFFF8FCFD:t==2?0xFFFFFCFF:t==3?0xFFF8FBF5:0xFFFFFCF5;}

    private JSONArray tasks(){return RoutineState.tasks(this);}
    private void save(JSONArray a){RoutineState.preferences(this).edit().putString("tasks",a.toString()).apply();}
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
                if(RoutineState.afterNine())return;
                JSONArray fresh=tasks();JSONObject task=fresh.optJSONObject(index);if(task==null)return;
                try{task.put("done",!task.optBoolean("done",false));}catch(Exception ignored){}
                save(fresh);renderOverlay();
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
                row.setOnClickListener(v->{if(RoutineState.afterNine())return;JSONArray fresh=RoutineState.temporaryTasks(this);JSONObject task=fresh.optJSONObject(tempIndex);if(task==null)return;try{task.put("done",!task.optBoolean("done",false));}catch(Exception ignored){}RoutineState.saveTemporaryTasks(this,fresh);renderOverlay();});
            }
        }
        TextView hint=label("Complete at least one habit to continue.",13,ink(),false);
        hint.setPadding(0,dp(8),0,dp(12));body.addView(hint);
        Button remind=new Button(this);
        remind.setAllCaps(false);remind.setTextColor(Color.WHITE);remind.setTextSize(16);
        remind.setBackground(shape(accent(),dp(18)));
        int minutes=RoutineState.intervalMinutes(this);
        String intervalText=minutes<60?minutes+" minutes":minutes==60?"1 hour":(minutes/60)+" hour"+(minutes/60==1?"":"s")+(minutes%60==0?"":" "+(minutes%60)+" minutes");
        remind.setText(doneCount()==tasks().length()?"All tasks completed · Close":"Remind me after "+intervalText);
        remind.setEnabled(doneCount()>0);remind.setAlpha(doneCount()>0?1f:.5f);
        remind.setOnClickListener(v->{
            if(doneCount()==0)return;
            if(RoutineState.allDone(this)){
                AlarmReceiver.cancel(this);AlarmReceiver.nextMorning(this);
            }else AlarmReceiver.scheduleNextReminder(this);
            closeOverlay();
        });
        body.addView(remind,new LinearLayout.LayoutParams(-1,dp(54)));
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
    @Override public void onDestroy(){if(overlay!=null){try{wm.removeView(overlay);}catch(Exception ignored){}overlay=null;}super.onDestroy();}
    @Override public IBinder onBind(Intent intent){return null;}
}