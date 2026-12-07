// SPDX-License-Identifier: Apache-2.0
package cn.eyeguard.distance;

import android.Manifest;
import android.app.AlertDialog;
import android.app.admin.DevicePolicyManager;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import androidx.activity.ComponentActivity;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

public final class MainActivity extends ComponentActivity {
    private static final int INK=0xff18312b, MUTED=0xff708279, GREEN=0xff087f73, BG=0xfff4f7f5;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private GuardSettings settings;
    private SetupWizard wizard;
    private LinearLayout root, body, navigation;
    private TextView status, detail, profileLabel, permissionLabel, recognitionNote;
    private Button startButton;
    private PreviewView preview;
    private DistanceGauge gauge;
    private int tab;
    private boolean attached, startAfterOverlay;
    private int pendingCalibration;
    private final Runnable tick=new Runnable() {
        @Override public void run() { update(); handler.postDelayed(this,400); }
    };
    @Override public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState); settings=new GuardSettings(this);
        getWindow().setStatusBarColor(BG); getWindow().setNavigationBarColor(BG);
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(getWindow(),false);
        root=new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL); root.setBackgroundColor(BG);
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(root,(view,insets)->{
            androidx.core.graphics.Insets bars=insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars()|androidx.core.view.WindowInsetsCompat.Type.displayCutout());
            root.setPadding(bars.left,bars.top,bars.right,bars.bottom); return insets;
        });
        setContentView(root);
        LinearLayout toolbar=new LinearLayout(this);toolbar.setGravity(Gravity.CENTER_VERTICAL);toolbar.setPadding(dp(22),dp(4),dp(16),dp(4));
        TextView appName=label(getString(R.string.app_name),15,GREEN);appName.setTypeface(null,Typeface.BOLD);toolbar.addView(appName,new LinearLayout.LayoutParams(0,-2,1));
        Button guide=button("使用向导",false);guide.setTag("setup_wizard");guide.setContentDescription("重新开启使用向导");guide.setOnClickListener(v->wizard.open());toolbar.addView(guide);
        root.addView(toolbar,new LinearLayout.LayoutParams(-1,-2));
        ScrollView scroll=new ScrollView(this); scroll.setFillViewport(true); scroll.setClipToPadding(false);
        body=new LinearLayout(this); body.setOrientation(LinearLayout.VERTICAL); body.setPadding(dp(22),dp(22),dp(22),dp(26));
        scroll.addView(body); root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        navigation=new LinearLayout(this); navigation.setPadding(dp(12),dp(7),dp(12),dp(8)); navigation.setBackgroundColor(Color.WHITE);
        root.addView(navigation,new LinearLayout.LayoutParams(-1,dp(66))); showTab(0);
        wizard=new SetupWizard(this,settings);wizard.restore(savedInstanceState);
    }
    void showTab(int selected) {
        detach(); tab=selected; body.removeAllViews(); navigation.removeAllViews();
        status=detail=profileLabel=permissionLabel=recognitionNote=null; startButton=null; gauge=null; preview=null;
        String[] names={"◎  守护","☷  设置","ⓘ  使用说明"};
        for(int i=0;i<names.length;i++) {
            final int index=i; TextView item=label(names[i],14,i==selected?GREEN:MUTED);
            item.setGravity(Gravity.CENTER); item.setTypeface(null,i==selected?Typeface.BOLD:Typeface.NORMAL);
            item.setBackground(shape(i==selected?0xffeaf4ef:Color.WHITE,16)); item.setOnClickListener(v->showTab(index));
            navigation.addView(item,new LinearLayout.LayoutParams(0,-1,1));
        }
        if(tab==0) home(); else if(tab==1) settingsPage(); else help(); update();
    }
    private void home() {
        TextView badge=label("  离线识别  ·  私密守护  ",12,GREEN); badge.setPadding(dp(10),dp(6),dp(10),dp(6)); badge.setBackground(shape(0xffe2f1e9,20));
        body.addView(badge,new LinearLayout.LayoutParams(-2,-2));
        addTitle("留一点距离","给眼睛多一点照顾。 ");
        LinearLayout card=card();
        LinearLayout top=new LinearLayout(this); top.setGravity(Gravity.CENTER_VERTICAL);
        status=label("尚未开启",15,GREEN); status.setTypeface(null,Typeface.BOLD); top.addView(status,new LinearLayout.LayoutParams(0,-2,1));
        TextView local=label("ON DEVICE",10,MUTED); top.addView(local); card.addView(top);
        gauge=new DistanceGauge(this); card.addView(gauge,new LinearLayout.LayoutParams(-1,dp(248)));
        detail=label("先完成个人标定，再开启守护",13,MUTED); detail.setGravity(Gravity.CENTER); card.addView(detail);
        LinearLayout rules=new LinearLayout(this); rules.setPadding(0,dp(20),0,dp(5));
        String[] metrics={"保护距离\n"+settings.limit()+" cm","恢复距离\n"+(settings.limit()+settings.recovery())+" cm","触发等待\n"+formatDelay()};
        for(String metric:metrics) { TextView value=label(metric,13,INK); value.setGravity(Gravity.CENTER); value.setLineSpacing(dp(5),1); rules.addView(value,new LinearLayout.LayoutParams(0,-2,1)); }
        card.addView(rules); body.addView(card,spaced());
        LinearLayout cameraCard=card();
        TextView cameraTitle=label("录入检测人脸与距离",16,INK); cameraTitle.setTypeface(null,Typeface.BOLD); cameraCard.addView(cameraTitle);
        profileLabel=label("",12,MUTED); profileLabel.setPadding(0,dp(7),0,dp(12)); cameraCard.addView(profileLabel);
        CheckBox compareFace=new CheckBox(this); compareFace.setText("进行人脸对比"); compareFace.setTextSize(14); compareFace.setTextColor(INK);
        compareFace.setMinHeight(dp(48)); compareFace.setButtonTintList(ColorStateList.valueOf(GREEN)); compareFace.setChecked(settings.ownerOnly());
        compareFace.setOnCheckedChangeListener((button,checked)->{settings.put("owner_only",checked);refreshService();update();});
        cameraCard.addView(compareFace,new LinearLayout.LayoutParams(-1,-2));
        FrameLayout cameraFrame=new FrameLayout(this); cameraFrame.setBackground(shape(0xffe6eee9,16)); cameraFrame.setClipToOutline(true);
        preview=new PreviewView(this); preview.setImplementationMode(PreviewView.ImplementationMode.COMPATIBLE);
        cameraFrame.addView(preview,new FrameLayout.LayoutParams(-1,-1));
        TextView frameHint=label("正对摄像头 · 保持双眼可见",12,Color.WHITE); frameHint.setGravity(Gravity.CENTER); frameHint.setBackgroundColor(0x77000000);
        FrameLayout.LayoutParams hintParams=new FrameLayout.LayoutParams(-1,dp(30),Gravity.BOTTOM); cameraFrame.addView(frameHint,hintParams);
        cameraCard.addView(cameraFrame,new LinearLayout.LayoutParams(-1,dp(170)));
        Button calibration=button("标定距离与人脸",false); calibration.setOnClickListener(v->calibrationDialog()); cameraCard.addView(calibration,buttonSpace());
        body.addView(cameraCard,body.indexOfChild(card),spaced());
        startButton=button("开启守护",true); startButton.setOnClickListener(v->{
            if(MonitorService.current!=null) {
                PasswordDialogs.verify(this,settings,"停止守护",password->{
                    MonitorService service=MonitorService.current;
                    if(service!=null&&!service.manualAction(MonitorService.STOP,password))return false;
                    attached=false;return true;
                },()->{});
            }
            else begin();
        }); body.addView(startButton,new LinearLayout.LayoutParams(-1,dp(56)));
        recognitionNote=label("",12,MUTED);
        recognitionNote.setLineSpacing(dp(4),1); recognitionNote.setGravity(Gravity.CENTER); recognitionNote.setPadding(0,dp(14),0,0); body.addView(recognitionNote);
    }
    private void settingsPage() {
        addTitle("按你的习惯守护","距离、动作和后台运行，一次设置好。 ");
        LinearLayout distances=card(); subtitle(distances,"距离与响应");
        slider(distances,"保护距离",GuardSettings.MIN_DISTANCE_CM,GuardSettings.MAX_DISTANCE_CM,settings.limit()," 厘米",v->{settings.put("limit",v);refreshService();});
        Button exactDistance=button("直接输入保护距离（20–500 厘米）",false);exactDistance.setOnClickListener(v->distanceDialog());distances.addView(exactDistance,buttonSpace());
        slider(distances,"恢复缓冲",3,GuardSettings.MAX_RECOVERY_CM,settings.recovery()," 厘米",v->{settings.put("recovery",v);refreshService();});
        paragraph(distances,"最远可设置 500 厘米（5 米）。距离越远，越需要清晰的正脸与充足光线；实际识别范围取决于摄像头。",12);
        slider(distances,"持续过近后触发",1,5,Math.max(1,settings.delayMillis()/1000)," 秒",v->{settings.put("delay",v*1000);refreshService();});
        paragraph(distances,"当前触发等待："+formatDelay()+"。拖动滑块可改为 1–5 秒。",12);
        toggle(distances,"距离足够后自动恢复","安全距离持续 1 秒后，解除弹窗或黑屏",settings.automatic(),v->{settings.put("automatic",v);refreshService();});
        toggle(distances,"触发时轻振动","提醒你调整使用距离",settings.vibration(),v->settings.put("vibration",v));
        body.addView(distances,spaced());
        LinearLayout actions=card(); subtitle(actions,"距离过近时");
        RadioGroup group=new RadioGroup(this); String[] keys={GuardSettings.BLACKOUT,GuardSettings.POPUP,GuardSettings.LOCK};
        String[] options={"黑屏保护 · 可自动恢复（推荐）","悬浮弹窗 · 可自动消失","系统锁屏 · 需要设备管理权限"};
        for(int i=0;i<keys.length;i++) {
            RadioButton choice=new RadioButton(this); choice.setId(View.generateViewId()); choice.setText(options[i]); choice.setTextSize(14); choice.setTextColor(INK); choice.setButtonTintList(ColorStateList.valueOf(GREEN));
            choice.setPadding(0,dp(10),0,dp(10)); group.addView(choice); choice.setChecked(keys[i].equals(settings.action()));
            String key=keys[i]; choice.setOnClickListener(v->{settings.put("action",key);refreshService();if(GuardSettings.LOCK.equals(key))activateAdmin();});
        }
        actions.addView(group); paragraph(actions,"黑屏通过遮罩降低亮度，摄像头仍可测距；系统锁屏后摄像头暂停，无法根据距离自动解锁。",12);
        body.addView(actions,spaced());
        LinearLayout password=card();subtitle(password,"暂停与停止密码");
        paragraph(password,"临时恢复、临时暂停和停止守护都需要输入正确密码，首页与通知栏同样生效。自动按距离恢复不需要密码。",13);
        paragraph(password,settings.passwordHint(),13);
        Button changePassword=button("修改操作密码",false);changePassword.setOnClickListener(v->PasswordDialogs.change(this,settings,()->showTab(1)));
        password.addView(changePassword,buttonSpace());body.addView(password,spaced());
        LinearLayout recognition=card(); subtitle(recognition,"人脸与摄像头");
        toggle(recognition,"仅对录入的人脸生效","需要本机人脸匹配和距离过近同时满足",settings.ownerOnly(),v->{settings.put("owner_only",v);refreshService();});
        toggle(recognition,"使用后置摄像头","默认使用前置；切换摄像头需单独标定",settings.rear(),v->{settings.put("rear",v);refreshService();Toast.makeText(this,"已切换摄像头，请重新确认标定",Toast.LENGTH_SHORT).show();});
        Button erase=button("删除当前摄像头的人脸与标定数据",false); erase.setOnClickListener(v->new AlertDialog.Builder(this).setTitle("删除本机标定？").setMessage("删除后需重新标定，才会继续触发保护。").setPositiveButton("删除",(d,w)->{settings.clearProfile();refreshService();Toast.makeText(this,"已删除",Toast.LENGTH_SHORT).show();}).setNegativeButton("取消",null).show());
        recognition.addView(erase,buttonSpace()); body.addView(recognition,spaced());
        LinearLayout background=card(); subtitle(background,"后台运行保障");
        permissionLabel=label("",13,MUTED); background.addView(permissionLabel);
        Button battery=button("允许后台运行 / 忽略电池优化",false); battery.setOnClickListener(v->batterySettings()); background.addView(battery,buttonSpace());
        Button vendor=button("打开系统应用设置（自启动与电池）",false); vendor.setOnClickListener(v->openSettings(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName())))); background.addView(vendor,buttonSpace());
        Button overlay=button("管理悬浮窗权限",false); overlay.setOnClickListener(v->openSettings(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:"+getPackageName())))); background.addView(overlay,buttonSpace());
        Button notifications=button("管理常驻通知权限",false); notifications.setOnClickListener(v->openSettings(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,getPackageName()))); background.addView(notifications,buttonSpace());
        toggle(background,"重启后通知提醒恢复","开机后点通知打开应用，再开启摄像头",settings.bootReminder(),v->settings.put("boot_reminder",v));
        paragraph(background,"建议在系统设置中允许自启动、将电池策略设为“不限制”，并将本应用锁定在最近任务中。强行停止应用或关闭系统摄像头权限会中断监测。",12); body.addView(background,spaced());
        LinearLayout admin=card(); subtitle(admin,"设备管理"); paragraph(admin,"仅系统锁屏动作需要此权限。卸载前请先停用设备管理。",12);
        Button remove=button("停用设备管理（卸载前使用）",false); remove.setOnClickListener(v->{((DevicePolicyManager)getSystemService(DEVICE_POLICY_SERVICE)).removeActiveAdmin(new ComponentName(this,GuardAdminReceiver.class));Toast.makeText(this,"已停用设备管理",Toast.LENGTH_SHORT).show();}); admin.addView(remove,buttonSpace()); body.addView(admin,spaced());
    }
    private void help() {
        addTitle("轻松开始","让每一次提醒，都有依据。 ");
        LinearLayout steps=card(); subtitle(steps,"首次使用 · 约 1 分钟");
        paragraph(steps,"1. 点击“开启守护”，允许摄像头、通知和悬浮窗权限。",15);
        paragraph(steps,"2. 点击“标定距离与人脸”。用尺子测量双眼到摄像头的距离，建议 40 cm。输入实际距离，正脸保持约 6 秒。",15);
        paragraph(steps,"3. 默认：已录入的人脸靠近到 30 cm 内并持续 1.8 秒，触发黑屏；退到 38 cm 外保持 1 秒，自动恢复。",15);
        paragraph(steps,"4. 设置中允许后台运行，并按手机品牌开启自启动、不限制电池和最近任务锁定。随后可以返回桌面或使用其他应用。",15);
        body.addView(steps,spaced());
        LinearLayout rules=card(); subtitle(rules,"智能判定规则");
        paragraph(rules,"离线人脸检测 → 验证双眼与头部角度 → 匹配录入特征 → 估算距离 → 多帧平滑 → 持续过近才响应。人脸对比的作用与设置方式可在右上角“使用向导”中查看。",14);
        paragraph(rules,"使用个人标定的眼间距变化估算厘米数。侧脸、弱光、遮眼和不同姿态会影响精度；建议正脸标定，变更摄像头后重新标定。单目测距不是专业测量仪器，人脸匹配也不是防伪身份认证。",14);
        paragraph(rules,"未看到有效人脸不触发新保护。提醒期间连续 3 秒无法识别会解除遮罩，避免遮挡造成无法恢复。手动“临时恢复”或“停止守护”需要操作密码，默认密码为 0000，可在设置中修改。",14);
        paragraph(rules,"保护距离支持 20–500 厘米，也可直接输入数值。恢复缓冲支持 3–100 厘米。远距离使用需确保人脸清晰，单目摄像头无法保证在所有距离都能准确识别。",14);
        body.addView(rules,spaced());
        LinearLayout limits=card(); subtitle(limits,"后台与锁屏说明");
        paragraph(limits,"使用摄像头前台服务及常驻通知，在切到其他应用后继续运行。关屏时暂停采集，解锁后尝试继续；其他应用占用摄像头时会等待或重试。厂商省电、清理进程、系统权限撤销和强制停止仍可能中断服务。",14);
        paragraph(limits,"开机不能直接在后台打开摄像头，会发送恢复提示，需要你打开应用重新开启。安卓不允许应用绕过密码自动解锁，所以需要自动恢复时请选择“黑屏保护”或“悬浮弹窗”。",14);
        body.addView(limits,spaced());
        LinearLayout privacy=card(); subtitle(privacy,"隐私与开源");
        paragraph(privacy,"没有联网权限。模型随 APK 安装，识别与测距均在本机完成，不保存摄像头照片或视频，仅保存标定参数与本机人脸特征。应用数据不参与系统云备份。",14);
        Button licenses=button("查看开源来源与许可",false); licenses.setOnClickListener(v->showLicenses()); privacy.addView(licenses,buttonSpace());
        paragraph(privacy,"眼睛守护 1.2.0 · Android 8.0 及以上",12); body.addView(privacy,spaced());
    }
    void calibrationDialog() {calibrationDialog(null);}
    void calibrationDialog(Runnable onCancelled) {
        LinearLayout content=new LinearLayout(this); content.setOrientation(LinearLayout.VERTICAL); content.setPadding(dp(24),dp(8),dp(24),dp(8));
        TextView text=label("请用尺子测量双眼到摄像头的实际距离。仅一人入镜，正脸、光线均匀，保持约 6 秒。标定会同时录入本机人脸特征。",14,MUTED); content.addView(text);
        LinearLayout distanceRow=new LinearLayout(this);distanceRow.setGravity(Gravity.CENTER_VERTICAL);
        EditText input=new EditText(this);input.setTag("calibration_distance");input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);input.setText("40");input.setSelectAllOnFocus(true);input.setHint("实际距离（20–500）");
        distanceRow.addView(input,new LinearLayout.LayoutParams(0,-2,1));
        TextView unit=label("厘米",16,INK);unit.setPadding(dp(12),0,dp(8),0);distanceRow.addView(unit);content.addView(distanceRow);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("标定距离与人脸").setView(content).setPositiveButton("开始标定",null).setNegativeButton("取消",(d,w)->{if(onCancelled!=null)onCancelled.run();}).create();
        dialog.setOnCancelListener(d->{if(onCancelled!=null)onCancelled.run();});
        dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            int cm; try {cm=Integer.parseInt(input.getText().toString());}catch(NumberFormatException e){cm=0;}
            if(cm<GuardSettings.MIN_DISTANCE_CM||cm>GuardSettings.MAX_DISTANCE_CM){input.setError("请输入 20–500 厘米的实际距离");return;}
            pendingCalibration=cm; dialog.dismiss();
            if(MonitorService.current!=null) {MonitorService.current.calibrate(cm);pendingCalibration=0;} else begin();
        })); dialog.show();
    }
    void distanceDialog(){
        LinearLayout content=new LinearLayout(this);content.setOrientation(LinearLayout.HORIZONTAL);content.setGravity(Gravity.CENTER_VERTICAL);content.setPadding(dp(24),dp(12),dp(24),dp(12));
        EditText input=new EditText(this);input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);input.setText(String.valueOf(settings.limit()));input.setSelectAllOnFocus(true);
        content.addView(input,new LinearLayout.LayoutParams(0,-2,1));TextView unit=label("厘米",16,INK);unit.setPadding(dp(12),0,0,0);content.addView(unit);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("保护距离（20–500 厘米）").setView(content).setPositiveButton("保存",null).setNegativeButton("取消",null).create();
        dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            int value;try{value=Integer.parseInt(input.getText().toString());}catch(NumberFormatException e){value=0;}
            if(value<GuardSettings.MIN_DISTANCE_CM||value>GuardSettings.MAX_DISTANCE_CM){input.setError("请输入 20–500 厘米");return;}
            settings.put("limit",value);refreshService();dialog.dismiss();showTab(1);
        }));dialog.show();
    }
    void begin() {
        java.util.ArrayList<String> permissions=new java.util.ArrayList<>();
        if(checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED) permissions.add(Manifest.permission.CAMERA);
        if(Build.VERSION.SDK_INT>=33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED) permissions.add(Manifest.permission.POST_NOTIFICATIONS);
        if(!permissions.isEmpty()) {requestPermissions(permissions.toArray(new String[0]),20);return;}
        beginWithPermission();
    }
    private void beginWithPermission() {
        if(checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED){Toast.makeText(this,"需要摄像头权限才能识别人脸和距离",Toast.LENGTH_LONG).show();return;}
        if(!Settings.canDrawOverlays(this)) {
            new AlertDialog.Builder(this).setTitle("允许显示距离提醒").setMessage("请允许“显示在其他应用上层”，这样你在使用其他应用时也能收到弹窗或黑屏保护。")
                    .setPositiveButton("去授权",(d,w)->{startAfterOverlay=true;openSettings(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:"+getPackageName())));})
                    .setNegativeButton("暂不开启",null).show();return;
        }
        try { ContextCompat.startForegroundService(this,new Intent(this,MonitorService.class)); }
        catch(RuntimeException e){Toast.makeText(this,"启动失败，请检查摄像头权限后重试",Toast.LENGTH_LONG).show();}
    }
    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] results) {
        super.onRequestPermissionsResult(code,permissions,results); if(code==20)beginWithPermission();
    }
    void activateAdmin() {
        DevicePolicyManager manager=(DevicePolicyManager)getSystemService(DEVICE_POLICY_SERVICE);
        ComponentName name=new ComponentName(this,GuardAdminReceiver.class);
        if(!manager.isAdminActive(name)) openSettings(new Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN,name).putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION,"仅用于人脸距离过近时执行系统锁屏。"));
    }
    void batterySettings() {
        PowerManager power=(PowerManager)getSystemService(POWER_SERVICE);
        if(power.isIgnoringBatteryOptimizations(getPackageName())) {Toast.makeText(this,"已允许忽略电池优化",Toast.LENGTH_SHORT).show();return;}
        openSettings(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,Uri.parse("package:"+getPackageName())));
    }
    void openSettings(Intent intent) {
        try{startActivity(intent);}catch(ActivityNotFoundException e){Toast.makeText(this,"系统未提供此设置入口，请在应用信息中设置",Toast.LENGTH_LONG).show();}
    }
    void refreshService() {if(MonitorService.current!=null)MonitorService.current.refresh();}
    void refreshHome() {showTab(tab);}
    private void update() {
        MonitorService service=MonitorService.current;
        if(service==null)attached=false;
        if(tab==0 && preview!=null && service!=null && !attached) {service.attachPreview(preview);attached=true;}
        if(service!=null && pendingCalibration>0) {service.calibrate(pendingCalibration);pendingCalibration=0;}
        MonitorService.Snapshot value=MonitorService.latest;
        if(status!=null)status.setText(service==null?"尚未开启":value.title());
        if(detail!=null)detail.setText(service==null?"开启后将在本机识别人脸与距离":value.detail());
        if(gauge!=null)gauge.update(service==null?Double.NaN:value.cm(),settings.limit(),service==null?"等待开启":value.title());
        if(profileLabel!=null)profileLabel.setText((settings.rear()?"后置摄像头":"前置摄像头")+" · "+(settings.calibrated()?"已标定 "+Math.round(settings.referenceDistance())+" cm":"未标定，完成后才触发保护")+"\n"+(settings.ownerOnly()?"仅对已录入的人脸生效":"对所有有效人脸生效"));
        if(recognitionNote!=null)recognitionNote.setText((settings.ownerOnly()?"双条件触发：人脸匹配 + 持续过近":"双条件触发：有效人脸 + 持续过近")+"\n黑屏保护可自动恢复；系统锁屏需手动解锁。");
        if(startButton!=null)startButton.setText(service==null?"开启守护":"停止守护");
        if(permissionLabel!=null) {
            PowerManager power=(PowerManager)getSystemService(POWER_SERVICE);
            boolean notify=Build.VERSION.SDK_INT<33||checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)==PackageManager.PERMISSION_GRANTED;
            permissionLabel.setText("摄像头："+(checkSelfPermission(Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED?"已允许":"待允许")+"  ·  悬浮窗："+(Settings.canDrawOverlays(this)?"已允许":"待允许")+"\n通知："+(notify?"已允许":"待允许")+"  ·  电池优化："+(power.isIgnoringBatteryOptimizations(getPackageName())?"已豁免":"建议豁免"));
        }
        if(wizard!=null)wizard.refresh();
    }
    private void detach(){if(attached&&MonitorService.current!=null)MonitorService.current.detachPreview();attached=false;}
    @Override protected void onResume(){super.onResume();if(startAfterOverlay){startAfterOverlay=false;if(Settings.canDrawOverlays(this))beginWithPermission();}handler.post(tick);}
    @Override protected void onStop(){handler.removeCallbacks(tick);detach();super.onStop();}
    @Override protected void onSaveInstanceState(Bundle out){super.onSaveInstanceState(out);if(wizard!=null)wizard.save(out);}
    @Override protected void onDestroy(){if(wizard!=null)wizard.dismiss();super.onDestroy();}
    private void showLicenses(){
        String[] names={"项目 Apache 2.0 许可","项目版权与署名","第三方组件说明","依赖许可与原始声明","MobileFaceNet 原始 MIT 许可","测距参考原始 MIT 许可"};
        String[] files={"LICENSE","NOTICE","THIRD_PARTY_NOTICES.md","DEPENDENCY_LICENSES.txt","mobilefacenet-MIT.txt","distance-MIT.txt"};
        new AlertDialog.Builder(this).setTitle("开源来源与许可").setItems(names,(dialog,index)->showLicenseDocument(names[index],files[index])).setNegativeButton("关闭",null).show();
    }
    private void showLicenseDocument(String title,String name){
        StringBuilder all=new StringBuilder();
        try(InputStream in=getAssets().open("licenses/"+name);java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream()){
            byte[] block=new byte[4096];int length;while((length=in.read(block))!=-1)out.write(block,0,length);
            all.append(new String(out.toByteArray(),StandardCharsets.UTF_8)).append("\n\n");
        }catch(Exception ignored){all.append("暂时无法读取许可文件，请查看项目附带的 licenses 目录。");}
        TextView text=label(all.toString(),12,INK);text.setPadding(dp(20),dp(12),dp(20),dp(12));ScrollView scroll=new ScrollView(this);scroll.addView(text);
        new AlertDialog.Builder(this).setTitle(title).setView(scroll).setPositiveButton("关闭",null).show();
    }
    private String formatDelay(){return String.format(java.util.Locale.CHINA,"%.1f 秒",settings.delayMillis()/1000.0);}
    private void addTitle(String title,String summary){TextView heading=label(title,29,INK);heading.setTypeface(null,Typeface.BOLD);heading.setPadding(0,dp(13),0,dp(7));body.addView(heading);TextView sub=label(summary,14,MUTED);sub.setPadding(0,0,0,dp(15));body.addView(sub);}
    private LinearLayout card(){LinearLayout card=new LinearLayout(this);card.setOrientation(LinearLayout.VERTICAL);card.setPadding(dp(19),dp(19),dp(19),dp(19));card.setBackground(shape(Color.WHITE,24));return card;}
    private void subtitle(LinearLayout parent,String text){TextView title=label(text,17,INK);title.setTypeface(null,Typeface.BOLD);title.setPadding(0,0,0,dp(8));parent.addView(title);}
    private void paragraph(LinearLayout parent,String text,int size){TextView view=label(text,size,MUTED);view.setLineSpacing(dp(5),1);view.setPadding(0,dp(9),0,dp(6));parent.addView(view);}
    private TextView label(String text,int size,int color){TextView view=new TextView(this);view.setText(text);view.setTextSize(size);view.setTextColor(color);return view;}
    private Button button(String text,boolean primary){Button button=new Button(this);button.setText(text);button.setTextSize(14);button.setAllCaps(false);button.setTextColor(primary?Color.WHITE:GREEN);button.setBackgroundTintList(ColorStateList.valueOf(primary?GREEN:0xffeaf4ef));button.setBackground(shape(primary?GREEN:0xffeaf4ef,16));button.setMinHeight(dp(50));button.setPadding(dp(12),dp(9),dp(12),dp(9));return button;}
    private GradientDrawable shape(int color,int radius){GradientDrawable drawable=new GradientDrawable();drawable.setColor(color);drawable.setCornerRadius(dp(radius));return drawable;}
    private LinearLayout.LayoutParams spaced(){LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-1,-2);params.bottomMargin=dp(18);return params;}
    private LinearLayout.LayoutParams buttonSpace(){LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-1,-2);params.topMargin=dp(12);return params;}
    private interface IntChange{void accept(int value);} private interface BoolChange{void accept(boolean value);}
    private void slider(LinearLayout parent,String title,int minimum,int maximum,int initial,String unit,IntChange change){
        TextView text=label(title+"  "+initial+unit,14,INK);text.setPadding(0,dp(12),0,dp(4));parent.addView(text);
        SeekBar bar=new SeekBar(this);bar.setMax(maximum-minimum);bar.setProgress(initial-minimum);bar.setProgressTintList(ColorStateList.valueOf(GREEN));bar.setThumbTintList(ColorStateList.valueOf(GREEN));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar b,int value,boolean user){text.setText(title+"  "+(value+minimum)+unit);if(user)change.accept(value+minimum);}public void onStartTrackingTouch(SeekBar b){}public void onStopTrackingTouch(SeekBar b){}});parent.addView(bar,new LinearLayout.LayoutParams(-1,dp(40)));
    }
    private void toggle(LinearLayout parent,String title,String summary,boolean initial,BoolChange change){
        LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(0,dp(12),0,dp(10));LinearLayout copy=new LinearLayout(this);copy.setOrientation(LinearLayout.VERTICAL);copy.setPadding(0,0,dp(10),0);
        copy.addView(label(title,14,INK));TextView description=label(summary,12,MUTED);description.setPadding(0,dp(4),0,0);copy.addView(description);row.addView(copy,new LinearLayout.LayoutParams(0,-2,1));
        Switch control=new Switch(this);control.setChecked(initial);control.setThumbTintList(new ColorStateList(new int[][]{new int[]{android.R.attr.state_checked},new int[]{}},new int[]{GREEN,0xffaab8b0}));control.setOnCheckedChangeListener((b,checked)->change.accept(checked));row.addView(control);parent.addView(row);
    }
    private int dp(int value){return Math.round(value*getResources().getDisplayMetrics().density);}
}
