// SPDX-License-Identifier: Apache-2.0
package cn.eyeguard.distance;

import android.app.Activity;
import android.app.AlertDialog;
import android.text.InputFilter;
import android.text.InputType;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

final class PasswordDialogs {
    static void verify(Activity activity,GuardSettings settings,String title,PasswordEntry.Submit submit,Runnable cancel) {
        AlertDialog dialog=new AlertDialog.Builder(activity).create();
        PasswordEntry entry=new PasswordEntry(activity,settings,title,false,password->{
            if(!submit.verify(password))return false;
            dialog.dismiss();return true;
        },()->{dialog.dismiss();cancel.run();});
        ScrollView scroll=new ScrollView(activity);scroll.addView(entry);dialog.setView(scroll);
        dialog.setOnCancelListener(d->cancel.run());dialog.show();
    }
    static void change(Activity activity,GuardSettings settings,Runnable updated) {
        int padding=Math.round(22*activity.getResources().getDisplayMetrics().density);
        LinearLayout content=new LinearLayout(activity);content.setOrientation(LinearLayout.VERTICAL);content.setPadding(padding,padding/2,padding,padding/2);
        TextView hint=new TextView(activity);hint.setText(settings.passwordHint()+"\n新密码使用 4–12 位数字，临时恢复和停止守护均需验证。");content.addView(hint);
        EditText current=field(activity,"当前密码"),replacement=field(activity,"新密码（4–12 位数字）"),confirm=field(activity,"再次输入新密码");
        content.addView(current);content.addView(replacement);content.addView(confirm);
        AlertDialog dialog=new AlertDialog.Builder(activity).setTitle("修改暂停与停止密码").setView(content).setPositiveButton("保存",null).setNegativeButton("取消",null).create();
        dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String old=current.getText().toString(),next=replacement.getText().toString();
            if(!settings.verifyPassword(old)){current.setError("当前密码不正确");return;}
            if(!next.matches("[0-9]{4,12}")){replacement.setError("请输入 4–12 位数字");return;}
            if(!next.equals(confirm.getText().toString())){confirm.setError("两次输入不一致");return;}
            if(!settings.changePassword(old,next)){current.setError("保存失败，请重试");return;}
            dialog.dismiss();Toast.makeText(activity,"操作密码已更新",Toast.LENGTH_SHORT).show();updated.run();
        }));dialog.show();
    }
    private static EditText field(Activity activity,String hint){
        EditText field=new EditText(activity);field.setHint(hint);field.setSingleLine(true);
        field.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(12)});return field;
    }
}
