// SPDX-License-Identifier: Apache-2.0
package cn.eyeguard.distance;

import android.Manifest;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.*;

/** A resumable guide that reads the actual permission and calibration state. */
final class SetupWizard {
    private static final int GREEN=0xff087f73, INK=0xff18312b, MUTED=0xff708279, STEPS=6;
    private final MainActivity activity;
    private final GuardSettings settings;
    private AlertDialog dialog;
    private TextView state;
    private Button action;
    private int step;
    private boolean waitingForCalibration, observedCalibration;
    private long calibrationRevision;

    SetupWizard(MainActivity activity, GuardSettings settings) { this.activity=activity;this.settings=settings; }

    void restore(Bundle saved) {
        if(saved!=null && saved.getBoolean("guide_waiting")) {
            step=2;waitingForCalibration=true;observedCalibration=saved.getBoolean("guide_observed");calibrationRevision=saved.getLong("guide_revision");
        } else if(saved!=null && saved.getBoolean("guide_open")) show(saved.getInt("guide_step"));
        else if(!settings.guideSeen()) show(0);
    }
    void save(Bundle out) {
        out.putBoolean("guide_open",isShowing());out.putInt("guide_step",step);
        out.putBoolean("guide_waiting",waitingForCalibration);out.putBoolean("guide_observed",observedCalibration);
        out.putLong("guide_revision",calibrationRevision);
    }
    void open() { waitingForCalibration=false;observedCalibration=false;show(0); }
    boolean isShowing() { return dialog!=null && dialog.isShowing(); }

    private void show(int requestedStep) {
        if(activity.isFinishing() || activity.isDestroyed()) return;
        dismiss();step=Math.max(0,Math.min(STEPS-1,requestedStep));
        LinearLayout content=new LinearLayout(activity);content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(24),dp(8),dp(24),dp(12));
        TextView progress=text("第 "+(step+1)+" / "+STEPS+" 步",12,GREEN);content.addView(progress);
        String[] titles={"欢迎使用眼睛守护","允许提醒与检测权限","录入人脸与距离","选择保护方式","保持后台运行","操作密码与开始使用"};
        TextView heading=text(titles[step],21,INK);heading.setTypeface(null,Typeface.BOLD);heading.setPadding(0,dp(10),0,dp(8));content.addView(heading);
        switch(step) {
            case 0 -> {
                paragraph(content,"距离太近时及时提醒，帮助你保持合适的用眼距离。黑屏保护和悬浮提醒可在距离足够后自动解除。");
                paragraph(content,"接下来会带你完成权限、个人标定、保护方式、后台运行与操作密码设置。向导会显示已完成的项目，任何一步都可以跳过。");
                paragraph(content,"人脸识别与测距在本机完成，不保存相机照片或视频。以后可随时点击右上角“使用向导”重新查看。");
            }
            case 1 -> {
                paragraph(content,"摄像头用于发现人脸并估算距离；悬浮窗让你使用其他应用时也能收到提醒；常驻通知用于显示后台监测状态。");
                state=state(content);action=button(content,"授权并开启守护",()->activity.begin());
                paragraph(content,"授权后会开始摄像头检测；未完成标定时不会触发距离保护。暂时不授权也可以继续了解其他设置。");
            }
            case 2 -> {
                paragraph(content,"用尺子测量双眼到摄像头的实际距离，建议 40 厘米。输入实际数值后，单人正脸、光线充足，保持约 6 秒，保存人脸特征与测距基准。");
                CheckBox compare=new CheckBox(activity);compare.setText("进行人脸对比");compare.setTextSize(15);compare.setTextColor(INK);compare.setMinHeight(dp(48));
                compare.setButtonTintList(ColorStateList.valueOf(GREEN));compare.setChecked(settings.ownerOnly());
                compare.setOnCheckedChangeListener((view,checked)->{settings.put("owner_only",checked);activity.refreshService();activity.refreshHome();refresh();});content.addView(compare);
                paragraph(content,"默认勾选：只有与录入人脸匹配且持续过近时，才触发保护。取消勾选：对所有有效人脸检测距离并保护，不核对身份。");
                paragraph(content,"两种模式都需要距离标定。前后摄像头分别保存标定，更换使用者建议重新标定。人脸对比用于减少误提醒，不能替代身份安全认证。");
                state=state(content);action=button(content,"开始标定",()->{
                    waitingForCalibration=true;observedCalibration=false;calibrationRevision=settings.calibrationRevision();dismiss();activity.showTab(0);
                    activity.calibrationDialog(()->{waitingForCalibration=false;show(2);});
                });
                paragraph(content,"标定期间会回到相机预览，完成后自动回到这一步；也可点右上角重新打开向导。");
            }
            case 3 -> {
                paragraph(content,"保护距离决定多近时提醒，恢复缓冲可以减少反复闪烁。可设置 20–500 厘米；实际识别范围取决于摄像头与光线。");
                state=state(content);button(content,"调整保护距离",activity::distanceDialog);
                RadioGroup options=new RadioGroup(activity);
                String[] keys={GuardSettings.BLACKOUT,GuardSettings.POPUP,GuardSettings.LOCK};
                String[] labels={"黑屏保护：可自动恢复（推荐）","悬浮提醒：可自动消失","系统锁屏：需手动解锁"};
                for(int i=0;i<keys.length;i++) {
                    RadioButton choice=new RadioButton(activity);choice.setId(View.generateViewId());choice.setText(labels[i]);choice.setTextSize(14);choice.setTextColor(INK);choice.setMinHeight(dp(48));
                    choice.setButtonTintList(ColorStateList.valueOf(GREEN));options.addView(choice);choice.setChecked(keys[i].equals(settings.action()));
                    String key=keys[i];choice.setOnClickListener(v->{settings.put("action",key);activity.refreshService();if(GuardSettings.LOCK.equals(key))activity.activateAdmin();refresh();});
                }
                content.addView(options);
                CheckBox automatic=new CheckBox(activity);automatic.setText("距离足够后自动恢复");automatic.setTextSize(14);automatic.setTextColor(INK);automatic.setMinHeight(dp(48));
                automatic.setButtonTintList(ColorStateList.valueOf(GREEN));automatic.setChecked(settings.automatic());
                automatic.setOnCheckedChangeListener((v,checked)->{settings.put("automatic",checked);activity.refreshService();});content.addView(automatic);
                paragraph(content,"黑屏保护是低亮度遮罩，可以继续测距。真正系统锁屏后摄像头暂停，需要手动解锁，无法按距离自动解锁。");
            }
            case 4 -> {
                paragraph(content,"开启守护后，切换到其他应用也可继续监测。常驻通知用来显示守护状态，电池优化豁免有助于减少后台中断。");
                state=state(content);action=button(content,"允许后台运行",activity::batterySettings);
                button(content,"打开系统应用设置",()->activity.openSettings(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+activity.getPackageName()))));
                paragraph(content,"请在手机系统中允许自启动和后台活动，电池策略选择“不限制”，并在最近任务中锁定本应用。厂商设置需你在手机上确认，向导只能检测电池优化状态。");
                paragraph(content,"关屏暂停采集，解锁后尝试恢复；重启后点击恢复通知再开启摄像头。强制停止或撤销权限会中断监测。");
            }
            case 5 -> {
                paragraph(content,"手动临时恢复、暂停或停止守护需要正确的操作密码，首页、提醒窗口和通知栏都生效。临时恢复暂停提醒 1 分钟，按安全距离自动恢复无需密码。");
                state=state(content);button(content,"修改操作密码",()->PasswordDialogs.change(activity,settings,this::refresh));
                paragraph(content,"该密码与手机的锁屏密码不同。点击“完成并开始”后，已标定时开启守护；尚未标定时先进入距离与人脸录入。");
            }
        }
        ScrollView scroll=new ScrollView(activity);scroll.setFillViewport(false);scroll.addView(content);
        dialog=new AlertDialog.Builder(activity).setTitle("使用向导").setView(scroll)
                .setNegativeButton("跳过向导",null)
                .setNeutralButton(step>0?"上一步":"",null)
                .setPositiveButton(step==STEPS-1?"完成并开始":"下一步",null).create();
        dialog.setOnCancelListener(d->skip());
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener(v->skip());
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setVisibility(step>0?View.VISIBLE:View.GONE);
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v->show(step-1));
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            if(step<STEPS-1)show(step+1);
            else { settings.put("guide_seen",true);waitingForCalibration=false;dismiss();activity.showTab(0);
                if(settings.calibrated())activity.begin();else activity.calibrationDialog(); }
        });refresh();
        if(dialog.getWindow()!=null)dialog.getWindow().setLayout(-1,-2);
    }

    void refresh() {
        if(waitingForCalibration) {
            MonitorService.Snapshot snapshot=MonitorService.latest;
            if(snapshot.title().startsWith("正在标定") || snapshot.calibration()>0)observedCalibration=true;
            if((settings.calibrated() && settings.calibrationRevision()!=calibrationRevision) || (observedCalibration && ("标定未完成".equals(snapshot.title()) || (!snapshot.title().startsWith("标定") && !snapshot.title().startsWith("正在标定"))))) {
                waitingForCalibration=false;show(2);
            }
        }
        if(!isShowing() || state==null)return;
        switch(step) {
            case 1 -> {
                boolean camera=activity.checkSelfPermission(Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED;
                boolean overlay=Settings.canDrawOverlays(activity);
                boolean notifications=Build.VERSION.SDK_INT<33 || activity.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)==PackageManager.PERMISSION_GRANTED;
                state.setText("摄像头："+allowed(camera)+"\n悬浮窗："+allowed(overlay)+"\n常驻通知："+allowed(notifications));
                action.setText(camera&&overlay&&notifications?"权限已就绪 · 开启守护":"授权并开启守护");
            }
            case 2 -> {
                state.setText((settings.rear()?"后置":"前置")+"摄像头："+(settings.calibrated()?"已标定 "+Math.round(settings.referenceDistance())+" 厘米":"尚未标定")+"\n当前模式："+(settings.ownerOnly()?"仅匹配的录入人脸":"所有有效人脸"));
                action.setText(settings.calibrated()?"重新标定距离与人脸":"开始标定");
            }
            case 3 -> state.setText("保护距离："+settings.limit()+" 厘米\n恢复距离："+(settings.limit()+settings.recovery())+" 厘米");
            case 4 -> {
                PowerManager power=(PowerManager)activity.getSystemService(MainActivity.POWER_SERVICE);
                boolean ignored=power.isIgnoringBatteryOptimizations(activity.getPackageName());
                state.setText("电池优化："+(ignored?"已豁免":"建议允许后台运行")+"\n守护服务："+(MonitorService.current!=null?"已开启":"尚未开启"));
                action.setText(ignored?"后台运行已允许":"允许后台运行");
            }
            case 5 -> state.setText(settings.passwordHint()+"\n保护距离："+settings.limit()+" 厘米\n个人标定："+(settings.calibrated()?"已完成":"尚未完成，下一步可录入"));
        }
    }
    private String allowed(boolean allowed) { return allowed?"已允许":"待允许"; }
    private void skip() { settings.put("guide_seen",true);waitingForCalibration=false;dismiss(); }
    void dismiss() { if(dialog!=null) { dialog.dismiss();dialog=null; }state=null;action=null; }
    private TextView text(String value,int size,int color) { TextView view=new TextView(activity);view.setText(value);view.setTextSize(size);view.setTextColor(color);view.setLineSpacing(dp(4),1);return view; }
    private void paragraph(LinearLayout parent,String value) { TextView view=text(value,14,MUTED);view.setPadding(0,dp(8),0,dp(8));parent.addView(view); }
    private TextView state(LinearLayout parent) { TextView view=text("",14,GREEN);view.setPadding(0,dp(12),0,dp(10));parent.addView(view);return view; }
    private Button button(LinearLayout parent,String value,Runnable clicked) { Button button=new Button(activity);button.setText(value);button.setAllCaps(false);button.setTextSize(14);button.setTextColor(GREEN);button.setMinHeight(dp(48));button.setOnClickListener(v->clicked.run());parent.addView(button,new LinearLayout.LayoutParams(-1,-2));return button; }
    private int dp(int value) { return Math.round(value*activity.getResources().getDisplayMetrics().density); }
}
