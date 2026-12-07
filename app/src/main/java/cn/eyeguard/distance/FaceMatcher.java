// SPDX-License-Identifier: Apache-2.0
package cn.eyeguard.distance;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PointF;
import android.media.Image;
import com.google.mlkit.vision.face.Face;
import com.google.mlkit.vision.face.FaceLandmark;
import org.tensorflow.lite.Interpreter;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Local MobileFaceNet enrollment and similarity; never writes camera images. */
final class FaceMatcher implements AutoCloseable {
    private final Interpreter interpreter;
    private final int side, size;
    FaceMatcher(Context context) throws Exception {
        byte[] bytes;
        try (InputStream in = context.getAssets().open("mobile_face_net.tflite"); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] block = new byte[8192]; int n;
            while ((n = in.read(block)) != -1) out.write(block, 0, n);
            bytes = out.toByteArray();
        }
        ByteBuffer model = ByteBuffer.allocateDirect(bytes.length).order(ByteOrder.nativeOrder()); model.put(bytes); model.rewind();
        interpreter = new Interpreter(model, new Interpreter.Options().setNumThreads(2));
        side = interpreter.getInputTensor(0).shape()[1];
        size = interpreter.getOutputTensor(0).shape()[1];
    }
    float[] embedding(Image image, int rotation, Face face) {
        Bitmap raw = rgb(image);
        Matrix rotate = new Matrix(); rotate.postRotate(rotation);
        Bitmap upright = Bitmap.createBitmap(raw, 0, 0, raw.getWidth(), raw.getHeight(), rotate, false);
        if (upright != raw) raw.recycle();
        try { return embedding(upright, face); }
        finally { upright.recycle(); }
    }
    float[] embedding(Bitmap upright, Face face) {
        FaceLandmark a = face.getLandmark(FaceLandmark.LEFT_EYE), b = face.getLandmark(FaceLandmark.RIGHT_EYE);
        if (a == null || b == null) return null;
        PointF left = a.getPosition(), right = b.getPosition();
        if (left.x > right.x) { PointF temp = left; left = right; right = temp; }
        // Similarity alignment keeps both eyes in a stable position across enrollment and use.
        float[] source = {left.x, left.y, right.x, right.y};
        float[] target = {side * .32f, side * .39f, side * .68f, side * .39f};
        Matrix align = new Matrix(); align.setPolyToPoly(source, 0, target, 0, 2);
        Bitmap crop = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(crop); canvas.drawColor(Color.rgb(127,127,127));
        canvas.drawBitmap(upright, align, new Paint(Paint.FILTER_BITMAP_FLAG));
        int[] pixels = new int[side * side]; crop.getPixels(pixels, 0, side, 0, 0, side, side); crop.recycle();
        ByteBuffer input = ByteBuffer.allocateDirect(side * side * 12).order(ByteOrder.nativeOrder());
        for (int pixel : pixels) {
            input.putFloat((((pixel >> 16) & 255) - 127.5f) / 128f);
            input.putFloat((((pixel >> 8) & 255) - 127.5f) / 128f);
            input.putFloat(((pixel & 255) - 127.5f) / 128f);
        }
        input.rewind(); float[][] output = new float[1][size]; interpreter.run(input, output);
        return normalize(output[0]);
    }
    static float[] normalize(float[] vector) {
        double square = 0; for (float v : vector) square += v*v;
        float norm = (float)Math.sqrt(square);
        if (norm < 1e-8f) return null;
        for (int i=0;i<vector.length;i++) vector[i] /= norm;
        return vector;
    }
    static double similarity(float[] one, float[] two) {
        if (one == null || two == null || one.length != two.length) return -1;
        double dot = 0; for (int i=0;i<one.length;i++) dot += one[i]*two[i]; return dot;
    }
    private Bitmap rgb(Image image) {
        int width=image.getWidth(), height=image.getHeight();
        Image.Plane[] planes=image.getPlanes();
        ByteBuffer y=planes[0].getBuffer(), u=planes[1].getBuffer(), v=planes[2].getBuffer();
        int[] pixels=new int[width*height];
        for(int row=0;row<height;row++) for(int col=0;col<width;col++) {
            int yy=(y.get(row*planes[0].getRowStride()+col*planes[0].getPixelStride())&255)-16;
            int uu=(u.get(row/2*planes[1].getRowStride()+col/2*planes[1].getPixelStride())&255)-128;
            int vv=(v.get(row/2*planes[2].getRowStride()+col/2*planes[2].getPixelStride())&255)-128;
            int c=Math.max(0,yy)*298;
            int r=clamp((c+409*vv+128)>>8), g=clamp((c-100*uu-208*vv+128)>>8), b=clamp((c+516*uu+128)>>8);
            pixels[row*width+col]=Color.rgb(r,g,b);
        }
        return Bitmap.createBitmap(pixels,width,height,Bitmap.Config.ARGB_8888);
    }
    private int clamp(int value) { return Math.min(255, Math.max(0,value)); }
    @Override public void close() { interpreter.close(); }
}
