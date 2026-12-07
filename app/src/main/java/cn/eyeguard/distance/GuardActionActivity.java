// SPDX-License-Identifier: Apache-2.0
package cn.eyeguard.distance;

import android.app.Activity;
import android.os.Bundle;

/** Notification actions must enter password verification instead of invoking a service command. */
public final class GuardActionActivity extends Activity {
    @Override public void onCreate(Bundle state){
        super.onCreate(state);String action=getIntent().getAction();MonitorService service=MonitorService.current;
        if(service==null || (!MonitorService.STOP.equals(action)&&!MonitorService.SNOOZE.equals(action))){finish();return;}
        if(service.authorizeOnProtection(action)){finish();return;}
        PasswordDialogs.verify(this,new GuardSettings(this),MonitorService.STOP.equals(action)?"停止守护":"临时恢复 · 暂停 1 分钟",password->{
            MonitorService current=MonitorService.current;
            if(current!=null&&!current.manualAction(action,password))return false;
            finish();return true;
        },this::finish);
    }
}
