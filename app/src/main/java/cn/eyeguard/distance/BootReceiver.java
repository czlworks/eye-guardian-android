// SPDX-License-Identifier: Apache-2.0
package cn.eyeguard.distance;

import android.Manifest;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;

public final class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        String action=intent.getAction();
        if (!Intent.ACTION_BOOT_COMPLETED.equals(action) && !Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) return;
        GuardSettings settings = new GuardSettings(context);
        // Modern Android forbids starting a camera FGS from BOOT_COMPLETED.
        // Ask for a visible user start instead of repeatedly attempting an illegal restart.
        if (settings.wanted() && settings.bootReminder()
                && (Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)) {
            MonitorService.notifyResume(context);
        }
    }
}
