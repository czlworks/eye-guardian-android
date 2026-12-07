// SPDX-License-Identifier: Apache-2.0
package cn.eyeguard.distance;

import android.Manifest;
import android.app.*;
import android.app.admin.DevicePolicyManager;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.graphics.PointF;
import android.media.Image;
import android.os.*;
import android.util.Size;
import androidx.annotation.OptIn;
import androidx.camera.core.*;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.LifecycleService;
import com.google.common.util.concurrent.ListenableFuture;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.face.*;
import java.lang.ref.WeakReference;
import java.util.*;
import java.util.concurrent.*;

public final class MonitorService extends LifecycleService {
    public static final String STOP="cn.eyeguard.STOP", SNOOZE="cn.eyeguard.SNOOZE";
    private static final String CHANNEL="guard_monitor", ALERT_CHANNEL="guard_alert";
    private static final int NOTIFICATION=100;
    public static volatile MonitorService current;
    public static volatile Snapshot latest = new Snapshot("尚未开启", "先完成个人标定，再开启守护", Double.NaN, false, false, 0);
    public record Snapshot(String title, String detail, double cm, boolean face, boolean active, int calibration) {}
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService analyzer = Executors.newSingleThreadExecutor();
    private final DistanceEngine engine = new DistanceEngine();
    private GuardSettings settings;
    private FaceDetector detector;
    private FaceMatcher matcher;
    private ProtectionOverlay overlay;
    private ProcessCameraProvider provider;
    private WeakReference<PreviewView> preview = new WeakReference<>(null);
    private boolean closing, foreground, cameraBound;
    private volatile boolean working;
    private volatile long lastAnalysis;
    private long lastResult, lastNotification, nextRetry, calibrationStarted;
    private volatile int calibrationCm;
    private int retries;
    private volatile int cameraGeneration;
    private final ArrayList<Double> calibrationSpans = new ArrayList<>();
    private final ArrayList<float[]> calibrationFaces = new ArrayList<>();
    private boolean boundRear;
    private boolean boundLongRange;

    private final BroadcastReceiver screen = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent intent) {
            String action=intent.getAction();
            if(Intent.ACTION_SCREEN_OFF.equals(action)) {
                releaseCamera(); overlay.hide(); engine.dismiss(SystemClock.elapsedRealtime(), 0);
                publish("屏幕已关闭", "解锁后继续守护", Double.NaN, false);
            } else if(Intent.ACTION_USER_PRESENT.equals(action) || Intent.ACTION_SCREEN_ON.equals(action)) {
                KeyguardManager keyguard=(KeyguardManager)getSystemService(KEYGUARD_SERVICE);
                if(!keyguard.isKeyguardLocked()) { retries=0; bindCamera(); }
            }
        }
    };
    private final Runnable heartbeat = new Runnable() {
        @Override public void run() {
            if(closing) return;
            if(engine.active() && SystemClock.elapsedRealtime()-lastResult>=3000) {
                DistanceEngine.Event lost=engine.update(SystemClock.elapsedRealtime(),Double.NaN,false,settings.limit(),settings.recovery(),settings.delayMillis(),settings.automatic());
                if(lost==DistanceEngine.Event.FACE_LOST) {overlay.hide();publish("画面已中断","已解除保护，等待摄像头恢复",Double.NaN,false);}
            }
            PowerManager power=(PowerManager)getSystemService(POWER_SERVICE);
            KeyguardManager keyguard=(KeyguardManager)getSystemService(KEYGUARD_SERVICE);
            if(power.isInteractive() && !keyguard.isKeyguardLocked()) {
                if(settings.rear()!=boundRear && provider!=null) { cancelCalibration(); bindCamera(); }
                if(SystemClock.elapsedRealtime()>=nextRetry && (!cameraBound || SystemClock.elapsedRealtime()-lastResult>12000)) {
                    nextRetry=SystemClock.elapsedRealtime()+15000;
                    if(retries++<6) bindCamera();
                    else publish("摄像头暂不可用", "可能被其他应用占用，请回到应用重新开启", Double.NaN, false);
                }
            }
            if(calibrationCm>0 && SystemClock.elapsedRealtime()-calibrationStarted>25000) {
                cancelCalibration(); publish("标定未完成", "请保持单人正脸、光线充足，然后重新标定",Double.NaN,false);
            }
            main.postDelayed(this, 2000);
        }
    };

    @Override public void onCreate() {
        super.onCreate(); current=this; settings=new GuardSettings(this);
        overlay=new ProtectionOverlay(this); channels(this);
        detector=FaceDetection.getClient(new FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
                .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL)
                .setMinFaceSize(.03f).enableTracking().build());
        analyzer.execute(() -> {
            try { matcher=new FaceMatcher(this); }
            catch(Exception e) { main.post(() -> publish("人脸模型加载失败", "请重新安装完整 APK",Double.NaN,false)); }
        });
        IntentFilter filter=new IntentFilter(); filter.addAction(Intent.ACTION_SCREEN_OFF);
        filter.addAction(Intent.ACTION_USER_PRESENT); filter.addAction(Intent.ACTION_SCREEN_ON);
        ContextCompat.registerReceiver(this,screen,filter,ContextCompat.RECEIVER_NOT_EXPORTED);
    }
    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        super.onStartCommand(intent, flags, startId);
        String action=intent==null?null:intent.getAction();
        if(STOP.equals(action)||SNOOZE.equals(action)) {
            // Old installed versions may still have service PendingIntents. They must not bypass the new gate.
            if(foreground) overlay.requestPassword(actionTitle(action),password->manualAction(action,password));
            else stopSelf();
            return foreground?START_STICKY:START_NOT_STICKY;
        }
        if(foreground) return START_STICKY;
        try {
            if(Build.VERSION.SDK_INT>=30) startForeground(NOTIFICATION,notification("正在准备摄像头"), ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA);
            else startForeground(NOTIFICATION,notification("正在准备摄像头"));
            foreground=true;
            if(checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED) throw new SecurityException("camera denied");
            settings.put("wanted",true); publish("正在启动", "正在加载离线人脸模型",Double.NaN,false);
            ListenableFuture<ProcessCameraProvider> future=ProcessCameraProvider.getInstance(this);
            future.addListener(() -> {
                try { provider=future.get(); bindCamera(); }
                catch(Exception e) { publish("摄像头启动失败","请关闭其他占用摄像头的应用后重试",Double.NaN,false); }
            },ContextCompat.getMainExecutor(this));
            main.post(heartbeat);
        } catch(RuntimeException e) { notifyResume(this); stopSelf(); return START_NOT_STICKY; }
        return START_STICKY;
    }

    public void attachPreview(PreviewView view) { preview=new WeakReference<>(view); if(provider!=null) bindCamera(); }
    public void detachPreview() { preview.clear(); if(provider!=null && !closing) bindCamera(); }
    public void refresh() {
        engine.dismiss(SystemClock.elapsedRealtime(),0); overlay.hide();
        if(provider!=null && (settings.rear()!=boundRear || (settings.limit()>100)!=boundLongRange)) { cancelCalibration(); bindCamera(); }
    }
    public void calibrate(int centimeters) {
        if(centimeters<GuardSettings.MIN_DISTANCE_CM || centimeters>GuardSettings.MAX_DISTANCE_CM)return;
        calibrationCm=centimeters; calibrationStarted=SystemClock.elapsedRealtime();
        calibrationSpans.clear(); calibrationFaces.clear(); engine.dismiss(SystemClock.elapsedRealtime(),0); overlay.hide();
        publish("正在标定", "保持实际距离 "+centimeters+" cm，正对摄像头",Double.NaN,false);
        if(provider!=null && centimeters>100 && !boundLongRange)bindCamera();
    }
    private void cancelCalibration() { calibrationCm=0; calibrationSpans.clear(); calibrationFaces.clear(); }
    public boolean authorizeOnProtection(String action){
        return overlay.isProtecting()&&overlay.requestPassword(actionTitle(action),password->manualAction(action,password));
    }
    public boolean manualAction(String action,String password){
        if(closing || (!STOP.equals(action)&&!SNOOZE.equals(action)) || !settings.verifyPassword(password))return false;
        if(SNOOZE.equals(action))snooze();
        else {settings.put("wanted",false);overlay.hide();stopSelf();}
        return true;
    }
    private String actionTitle(String action){return STOP.equals(action)?"停止守护":"临时恢复 · 暂停 1 分钟";}
    private void snooze() {
        engine.dismiss(SystemClock.elapsedRealtime(),60000); overlay.hide();
        ((NotificationManager)getSystemService(NOTIFICATION_SERVICE)).cancel(101);
        publish("临时恢复", "已暂停提醒 1 分钟，测距继续",latest.cm(),latest.face());
    }

    @SuppressWarnings("deprecation")
    private void bindCamera() {
        if(provider==null || closing) return;
        PowerManager power=(PowerManager)getSystemService(POWER_SERVICE);
        KeyguardManager keyguard=(KeyguardManager)getSystemService(KEYGUARD_SERVICE);
        if(!power.isInteractive() || keyguard.isKeyguardLocked()) return;
        releaseCamera(); boundRear=settings.rear();boundLongRange=settings.limit()>100 || calibrationCm>100;
        CameraSelector selector=new CameraSelector.Builder().requireLensFacing(boundRear?CameraSelector.LENS_FACING_BACK:CameraSelector.LENS_FACING_FRONT).build();
        try {
            if(!provider.hasCamera(selector)) { publish("未找到所选摄像头","请在设置中切换前置或后置摄像头",Double.NaN,false); nextRetry=SystemClock.elapsedRealtime()+60000; return; }
            Size resolution=boundLongRange?new Size(1280,960):new Size(640,480);
            ImageAnalysis analysis=new ImageAnalysis.Builder().setTargetResolution(resolution)
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build();
            analysis.setAnalyzer(analyzer,this::analyze);
            PreviewView view=preview.get();
            Camera camera;
            if(view!=null) {
                Preview cameraPreview=new Preview.Builder().setTargetResolution(resolution).build();
                cameraPreview.setSurfaceProvider(view.getSurfaceProvider());
                camera=provider.bindToLifecycle(this,selector,cameraPreview,analysis);
            } else camera=provider.bindToLifecycle(this,selector,analysis);
            cameraBound=true; lastResult=SystemClock.elapsedRealtime(); nextRetry=lastResult+15000;
            camera.getCameraInfo().getCameraState().observe(this,state -> {
                if(state.getError()!=null) {
                    overlay.hide(); engine.dismiss(SystemClock.elapsedRealtime(),0);
                    publish("摄像头暂时不可用","其他应用使用完摄像头后会尝试恢复",Double.NaN,false);
                }
            });
        } catch(Exception e) {
            cameraBound=false; publish("摄像头暂不可用","请检查权限或关闭占用摄像头的应用",Double.NaN,false);
        }
    }
    private void releaseCamera() { cameraGeneration++; if(provider!=null) provider.unbindAll(); cameraBound=false; }

    @OptIn(markerClass=ExperimentalGetImage.class)
    private void analyze(ImageProxy proxy) {
        long now=SystemClock.elapsedRealtime();
        if(closing || working || now-lastAnalysis<250) { proxy.close(); return; }
        Image image=proxy.getImage();
        if(image==null) { proxy.close(); return; }
        lastAnalysis=now; working=true;
        int generation=cameraGeneration;
        int rotation=proxy.getImageInfo().getRotationDegrees();
        InputImage input=InputImage.fromMediaImage(image,rotation);
        detector.process(input).addOnSuccessListener(analyzer,faces -> {
            try {
                if(closing) return;
                Face face=faces.stream().max(Comparator.comparingInt(f -> f.getBoundingBox().width()*f.getBoundingBox().height())).orElse(null);
                boolean valid=face!=null;
                float span=0; float[] vector=null;
                String reason=faces.isEmpty()?"未检测到人脸，保持自然使用即可":"请正对摄像头，并让双眼清晰可见";
                if(valid) {
                    FaceLandmark left=face.getLandmark(FaceLandmark.LEFT_EYE),right=face.getLandmark(FaceLandmark.RIGHT_EYE);
                    valid=left!=null && right!=null && Math.abs(face.getHeadEulerAngleY())<=25 && Math.abs(face.getHeadEulerAngleX())<=25;
                    if(valid) {
                        PointF a=left.getPosition(), b=right.getPosition();
                        double eyePixels=Math.hypot(a.x-b.x,a.y-b.y);
                        valid=eyePixels>=12;
                        span=(float)(eyePixels/Math.min(image.getWidth(),image.getHeight())/Math.cos(Math.toRadians(face.getHeadEulerAngleY())));
                        if(valid && (settings.ownerOnly() || calibrationCm>0)) {
                            if(matcher!=null) vector=matcher.embedding(image,rotation,face);
                            if(vector==null) { valid=false; reason="人脸模型未就绪，请稍候"; }
                        }
                    }
                }
                final boolean quality=valid;
                final float measuredSpan=span;
                final float[] measuredFace=vector;
                final String detail=reason;
                final int count=faces.size();
                main.post(() -> {if(generation==cameraGeneration)accept(quality,measuredSpan,measuredFace,detail,count);});
            } catch(RuntimeException e) { main.post(() -> accept(false,0,null,"当前画面无法识别，请改善光线后重试",0)); }
            finally { working=false; proxy.close(); }
        }).addOnFailureListener(analyzer,e -> {
            working=false; proxy.close(); main.post(() -> accept(false,0,null,"人脸检测暂不可用，请重新开启守护",0));
        });
    }

    private void accept(boolean valid,float span,float[] vector,String reason,int faceCount) {
        if(closing) return;
        long now=SystemClock.elapsedRealtime(); lastResult=now; retries=0;
        if(calibrationCm>0) {
            if(!valid || faceCount!=1 || vector==null) {
                calibrationSpans.clear(); calibrationFaces.clear();
                publish("正在标定",faceCount>1?"画面中请只保留一张人脸":"保持单人正脸，距离 "+calibrationCm+" cm，光线均匀",Double.NaN,valid); return;
            }
            if(!calibrationFaces.isEmpty() && FaceMatcher.similarity(calibrationFaces.get(0),vector)<.62) {
                calibrationSpans.clear(); calibrationFaces.clear();
                publish("标定中，请保持同一张正脸","录入期间避免遮挡、换人或转头",Double.NaN,true); return;
            }
            calibrationSpans.add((double)span); calibrationFaces.add(vector);
            publish("正在标定", "保持不动 · "+calibrationSpans.size()+" / 24",Double.NaN,true);
            if(calibrationSpans.size()>=24) {
                double[] values=calibrationSpans.stream().mapToDouble(Double::doubleValue).toArray();
                double median=DistanceEngine.median(values), variance=0;
                for(double value:values) variance+=(value-median)*(value-median);
                if(Math.sqrt(variance/values.length)/median>.08) {
                    calibrationSpans.clear(); calibrationFaces.clear();
                    publish("标定中，请保持稳定","保持固定距离，避免前后晃动",Double.NaN,true); return;
                }
                float[] average=new float[vector.length];
                for(float[] entry:calibrationFaces) for(int i=0;i<average.length;i++) average[i]+=entry[i];
                settings.template(FaceMatcher.normalize(average)); settings.calibrate((float)median,calibrationCm);
                cancelCalibration(); engine.dismiss(now,2000);
                publish("标定完成","已保存个人距离与人脸特征，正在守护",Double.NaN,true);
            }
            return;
        }
        if(!settings.calibrated()) {
            publish("需要个人标定","点击“标定距离与人脸”，完成后才会触发保护",Double.NaN,valid); return;
        }
        if(valid && settings.ownerOnly() && FaceMatcher.similarity(vector,settings.template())<.62) {
            valid=false; reason="当前人脸未匹配已录入的人脸，不触发保护";
        }
        double cm=valid?DistanceEngine.estimate(settings.referenceDistance(),settings.referenceSpan(),span):Double.NaN;
        DistanceEngine.Event event=engine.update(now,cm,valid,settings.limit(),settings.recovery(),settings.delayMillis(),settings.automatic());
        if(event==DistanceEngine.Event.TRIGGER) protect();
        if(event==DistanceEngine.Event.RESTORE || event==DistanceEngine.Event.FACE_LOST) {
            overlay.hide(); ((NotificationManager)getSystemService(NOTIFICATION_SERVICE)).cancel(101);
        }
        double filtered=engine.distance();
        overlay.update(filtered);
        String title=engine.active()?"保护中":!valid?"等待有效人脸":cm<settings.limit()?"距离偏近":"距离合适";
        if(engine.mutedRemaining(now)>0) title="提醒已暂停 "+(engine.mutedRemaining(now)/1000+1)+" 秒";
        String detail=!valid?reason:settings.ownerOnly()?"已匹配录入人脸 · 本机离线识别":"已确认有效人脸 · 本机离线检测";
        publish(title,detail,filtered,valid);
    }
    private void protect() {
        if(settings.vibration()) {
            Vibrator vibrator=(Vibrator)getSystemService(VIBRATOR_SERVICE);
            if(vibrator!=null && vibrator.hasVibrator()) vibrator.vibrate(VibrationEffect.createOneShot(160,VibrationEffect.DEFAULT_AMPLITUDE));
        }
        boolean locked=false;
        if(GuardSettings.LOCK.equals(settings.action())) {
            DevicePolicyManager policy=(DevicePolicyManager)getSystemService(DEVICE_POLICY_SERVICE);
            ComponentName admin=new ComponentName(this,GuardAdminReceiver.class);
            if(policy.isAdminActive(admin)) {
                try { policy.lockNow(); locked=true; } catch(SecurityException ignored) {}
            }
        }
        if(!locked) {
            boolean shown=overlay.show(!GuardSettings.POPUP.equals(settings.action()),settings.limit(),settings.limit()+settings.recovery(),settings.automatic(),password->manualAction(SNOOZE,password),password->manualAction(STOP,password));
            if(!shown) {
                NotificationCompat.Builder reminder=new NotificationCompat.Builder(this,ALERT_CHANNEL).setSmallIcon(R.drawable.ic_notification)
                        .setContentTitle("距离过近，请远离屏幕").setContentText("请退到 "+(settings.limit()+settings.recovery())+" cm 以外")
                        .setContentIntent(openIntent(this)).setAutoCancel(true);
                ((NotificationManager)getSystemService(NOTIFICATION_SERVICE)).notify(101,reminder.build());
            }
        }
    }
    private void publish(String title,String detail,double cm,boolean face) {
        latest=new Snapshot(title,detail,cm,face,engine.active(),calibrationCm>0?calibrationSpans.size()*100/24:0);
        long now=SystemClock.elapsedRealtime();
        if(foreground && now-lastNotification>2500) {
            lastNotification=now;
            ((NotificationManager)getSystemService(NOTIFICATION_SERVICE)).notify(NOTIFICATION,notification(title+(Double.isFinite(cm)?" · 约 "+Math.round(cm)+" cm":"")));
        }
    }
    private Notification notification(String text) {
        PendingIntent stop=PendingIntent.getActivity(this,1,new Intent(this,GuardActionActivity.class).setAction(STOP),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        PendingIntent pause=PendingIntent.getActivity(this,2,new Intent(this,GuardActionActivity.class).setAction(SNOOZE),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        return new NotificationCompat.Builder(this,CHANNEL).setSmallIcon(R.drawable.ic_notification)
                .setContentTitle("眼睛守护 · 后台监测中").setContentText(text).setOngoing(true).setSilent(true)
                .setContentIntent(openIntent(this)).addAction(0,"暂停 1 分钟",pause).addAction(0,"停止",stop)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE).build();
    }
    static void channels(Context context) {
        NotificationManager manager=(NotificationManager)context.getSystemService(NOTIFICATION_SERVICE);
        manager.createNotificationChannel(new NotificationChannel(CHANNEL,"后台距离监测",NotificationManager.IMPORTANCE_LOW));
        manager.createNotificationChannel(new NotificationChannel(ALERT_CHANNEL,"距离提醒与恢复提示",NotificationManager.IMPORTANCE_HIGH));
    }
    private static PendingIntent openIntent(Context context) {
        return PendingIntent.getActivity(context,0,new Intent(context,MainActivity.class),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
    }
    static void notifyResume(Context context) {
        channels(context);
        Notification notification=new NotificationCompat.Builder(context,ALERT_CHANNEL).setSmallIcon(R.drawable.ic_notification)
                .setContentTitle("点击恢复眼睛守护").setContentText("系统重启或结束监测后，需要打开应用重新开启摄像头")
                .setContentIntent(openIntent(context)).setAutoCancel(true).build();
        ((NotificationManager)context.getSystemService(NOTIFICATION_SERVICE)).notify(102,notification);
    }
    @Override public void onDestroy() {
        closing=true; main.removeCallbacksAndMessages(null); overlay.hide(); releaseCamera();
        try { unregisterReceiver(screen); } catch(RuntimeException ignored) {}
        detector.close();
        // Queue model cleanup after outstanding analysis work to avoid use-after-close.
        analyzer.execute(() -> { if(matcher!=null) matcher.close(); }); analyzer.shutdown();
        ((NotificationManager)getSystemService(NOTIFICATION_SERVICE)).cancel(101);
        stopForeground(STOP_FOREGROUND_REMOVE); if(current==this) current=null;
        latest=new Snapshot("守护已停止","点击开启后继续监测",Double.NaN,false,false,0);
        super.onDestroy();
    }
}
