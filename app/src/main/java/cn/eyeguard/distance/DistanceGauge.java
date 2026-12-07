// SPDX-License-Identifier: Apache-2.0
package cn.eyeguard.distance;

import android.content.Context;
import android.graphics.*;
import android.view.View;

final class DistanceGauge extends View {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bounds=new RectF();
    private double distance=Double.NaN;
    private int limit=30;
    private String state="等待开启";
    DistanceGauge(Context context) { super(context); setLayerType(View.LAYER_TYPE_SOFTWARE,null); }
    void update(double cm,int limit,String state) { this.distance=cm; this.limit=limit; this.state=state; invalidate(); }
    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float density=getResources().getDisplayMetrics().density;
        float cx=getWidth()/2f, cy=getHeight()/2f-8*density;
        float radius=Math.min(getWidth()*.37f,getHeight()*.36f);
        bounds.set(cx-radius,cy-radius,cx+radius,cy+radius);
        paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(12*density); paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setColor(Color.rgb(228,239,233)); canvas.drawArc(bounds,140,260,false,paint);
        boolean close=Double.isFinite(distance)&&distance<limit;
        paint.setColor(close?Color.rgb(217,139,56):Color.rgb(8,127,115));
        float fraction=Double.isFinite(distance)?Math.max(.08f,Math.min(1f,(float)distance/(limit+20))):.12f;
        canvas.drawArc(bounds,140,260*fraction,false,paint);
        paint.setStyle(Paint.Style.FILL); paint.setTextAlign(Paint.Align.CENTER);
        paint.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL)); paint.setTextSize(58*density);
        paint.setColor(Color.rgb(24,49,43));
        canvas.drawText(Double.isFinite(distance)?String.valueOf(Math.round(distance)):"—",cx,cy+12*density,paint);
        paint.setTypeface(Typeface.create("sans-serif",Typeface.NORMAL)); paint.setTextSize(13*density); paint.setColor(Color.rgb(108,128,119));
        canvas.drawText(Double.isFinite(distance)?"估算距离 · cm":"等待有效人脸",cx,cy+39*density,paint);
        paint.setTextSize(14*density); paint.setColor(close?Color.rgb(172,104,26):Color.rgb(8,127,115));
        canvas.drawText(state,cx,cy+radius+22*density,paint);
    }
}
