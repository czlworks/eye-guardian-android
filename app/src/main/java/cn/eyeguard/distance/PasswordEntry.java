// SPDX-License-Identifier: Apache-2.0
package cn.eyeguard.distance;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** An in-window numeric keypad works on application overlays without stealing IME focus. */
final class PasswordEntry extends LinearLayout {
    interface Submit { boolean verify(String password); }
    private final StringBuilder digits=new StringBuilder();
    private final TextView display,error;
    private final Button confirm;
    PasswordEntry(Context context, GuardSettings settings, String title, boolean dark, Submit submit, Runnable cancel) {
        super(context);setOrientation(VERTICAL);setPadding(dp(12),dp(6),dp(12),dp(6));
        int foreground=dark?Color.WHITE:0xff18312b, secondary=dark?0xffbdd4ce:0xff708279;
        TextView heading=text(title,21,foreground);heading.setTypeface(null,Typeface.BOLD);addView(heading);
        addView(text("请输入操作密码",14,secondary));
        TextView hint=text(settings.passwordHint(),13,secondary);hint.setTag("password_hint");addView(hint);
        display=text("输入 4–12 位数字密码",19,foreground);display.setTag("password_display");
        display.setPadding(dp(8),dp(12),dp(8),dp(12));display.setBackgroundColor(dark?0xff18312b:0xffeaf4ef);addView(display);
        error=text("",12,dark?0xffffc7aa:0xffb53c26);error.setTag("password_error");addView(error);
        String[][] keys={{"1","2","3"},{"4","5","6"},{"7","8","9"},{"清空","0","删除"}};
        for(String[] line:keys) {
            LinearLayout row=new LinearLayout(context);
            for(String key:line) {
                Button button=new Button(context);button.setText(key);button.setTextSize(18);button.setAllCaps(false);
                button.setMinWidth(0);button.setMinimumWidth(0);button.setMinHeight(0);button.setMinimumHeight(0);
                button.setPadding(0,0,0,0);button.setContentDescription(key.equals("删除")?"删除一位密码":key);
                LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(0,dp(44),1);params.setMargins(dp(2),dp(2),dp(2),dp(2));
                row.addView(button,params);
                button.setOnClickListener(v->{
                    if(key.equals("清空"))digits.setLength(0);
                    else if(key.equals("删除")){if(digits.length()>0)digits.deleteCharAt(digits.length()-1);}
                    else if(digits.length()<12)digits.append(key);
                    error.setText("");updateDisplay();
                });
            }
            addView(row);
        }
        LinearLayout actions=new LinearLayout(context);
        Button back=new Button(context);back.setText("取消");back.setOnClickListener(v->{digits.setLength(0);cancel.run();});
        confirm=new Button(context);confirm.setText("验证并继续");confirm.setTag("password_confirm");
        confirm.setOnClickListener(v->{
            String value=digits.toString();
            if(submit.verify(value)){digits.setLength(0);return;}
            digits.setLength(0);updateDisplay();error.setText("密码不正确，请重试");
        });
        actions.addView(back,new LinearLayout.LayoutParams(0,dp(52),1));actions.addView(confirm,new LinearLayout.LayoutParams(0,dp(52),1));
        addView(actions);updateDisplay();
    }
    private void updateDisplay(){
        StringBuilder mask=new StringBuilder();for(int i=0;i<digits.length();i++)mask.append("● ");
        display.setText(digits.length()==0?"输入 4–12 位数字密码":mask.toString());
        if(confirm!=null)confirm.setEnabled(digits.length()>=4);
    }
    private TextView text(String text,int sp,int color){TextView v=new TextView(getContext());v.setText(text);v.setTextSize(sp);v.setTextColor(color);v.setGravity(Gravity.CENTER);v.setPadding(0,dp(5),0,dp(5));return v;}
    private int dp(int value){return Math.round(value*getResources().getDisplayMetrics().density);}
}
