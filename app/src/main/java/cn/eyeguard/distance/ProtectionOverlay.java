// SPDX-License-Identifier: Apache-2.0
package cn.eyeguard.distance;

import android.content.Context;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

final class ProtectionOverlay {
    private final Context context;
    private final WindowManager windows;
    private View view;
    private LinearLayout root;
    private TextView distanceLabel;
    private boolean protection,blackout,automatic;
    private int limit,restoreAt;
    private PasswordEntry.Submit pauseAction,stopAction;
    ProtectionOverlay(Context context) {
        this.context = context; windows = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
    }
    boolean show(boolean blackout, int limit, int restoreAt, boolean automatic, PasswordEntry.Submit dismiss, PasswordEntry.Submit stop) {
        hide();
        this.blackout=blackout;this.limit=limit;this.restoreAt=restoreAt;this.automatic=automatic;
        pauseAction=dismiss;stopAction=stop;protection=true;
        return attach(blackout,()->renderProtection());
    }
    boolean isProtecting(){return view!=null&&protection;}
    boolean requestPassword(String title,PasswordEntry.Submit submit){
        if(view==null){protection=false;return attach(false,()->renderPassword(title,submit));}
        renderPassword(title,submit);return true;
    }
    private void renderPassword(String title,PasswordEntry.Submit submit){
        root.removeAllViews();distanceLabel=null;
        root.addView(new PasswordEntry(context,new GuardSettings(context),title,true,submit,()->{
            if(protection)renderProtection();else hide();
        }),new LinearLayout.LayoutParams(-1,-2));
    }
    private boolean attach(boolean blackout,Runnable content){
        if (!Settings.canDrawOverlays(context)) return false;
        root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL); root.setGravity(Gravity.CENTER);
        root.setPadding(dp(28), dp(32), dp(28), dp(28));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(blackout ? Color.BLACK : Color.rgb(13, 43, 40));
        bg.setCornerRadius(blackout ? 0 : dp(26)); root.setBackground(bg);
        content.run();
        ScrollView scroll=new ScrollView(context);scroll.setFillViewport(true);scroll.setBackground(bg);
        scroll.addView(root,new ScrollView.LayoutParams(-1,-2));
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                blackout ? -1 : Math.min(dp(380), context.getResources().getDisplayMetrics().widthPixels - dp(32)),
                blackout ? -1 : -2, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.CENTER;
        if (blackout) params.screenBrightness = 0.01f;
        if (Build.VERSION.SDK_INT >= 28 && blackout) params.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        try { windows.addView(scroll, params); view = scroll; return true; }
        catch (RuntimeException ignored) { root=null;distanceLabel = null; return false; }
    }
    private void renderProtection(){
        root.removeAllViews();
        TextView emblem = text("◎", 50, Color.rgb(137, 230, 196));
        TextView title = text("离远一点，让眼睛歇一歇", 23, Color.WHITE);
        title.setTypeface(null, Typeface.BOLD);
        distanceLabel = text("已连续靠近 · 保护距离 " + limit + " cm", 16, Color.rgb(189, 212, 206));
        TextView message = text(automatic ? "退到 " + restoreAt + " 厘米以外并保持片刻，自动恢复" : "手动恢复或停止守护，需要输入操作密码", 15, Color.rgb(189, 212, 206));
        root.addView(emblem); root.addView(title); root.addView(distanceLabel); root.addView(message);
        Button snooze = new Button(context); snooze.setText("临时恢复 · 暂停提醒 1 分钟"); snooze.setAllCaps(false);
        snooze.setOnClickListener(v -> requestPassword("临时恢复 · 暂停 1 分钟",pauseAction));
        LinearLayout.LayoutParams buttonParams = new LinearLayout.LayoutParams(-1, dp(52)); buttonParams.topMargin = dp(24);
        root.addView(snooze, buttonParams);
        TextView stopButton = text("停止守护", 15, Color.rgb(189, 212, 206));
        stopButton.setPadding(dp(16), dp(16), dp(16), dp(8));
        stopButton.setOnClickListener(v -> requestPassword("停止守护",stopAction)); root.addView(stopButton);
    }
    void update(double cm) {
        if (distanceLabel != null && Double.isFinite(cm)) distanceLabel.setText("当前约 " + Math.round(cm) + " cm · 保持正对摄像头");
    }
    void hide() {
        if (view != null) { try { windows.removeView(view); } catch (RuntimeException ignored) {} view = null; }
        root=null;distanceLabel = null;protection=false;
    }
    private TextView text(String value, int sp, int color) {
        TextView label = new TextView(context); label.setText(value); label.setTextSize(sp);
        label.setTextColor(color); label.setGravity(Gravity.CENTER); label.setPadding(0, dp(8), 0, dp(8)); return label;
    }
    private int dp(int value) { return Math.round(value * context.getResources().getDisplayMetrics().density); }
}
