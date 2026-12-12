package com.modavd.applist;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.View;

/** A static backdrop inspired by the peaks in the ModAVD logo. The grid scrolls independently above it. */
final class Dusk extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Path ridge = new Path();
    private Shader sky, glow, slope;
    private float sunX, sunY, radius;

    Dusk(Context context) {
        super(context);
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        sunX = w * .67f;
        sunY = h * .73f;
        radius = Math.min(w, h) * .058f;
        sky = new LinearGradient(0, 0, 0, h, new int[] {
                0xFF10172E, 0xFF25345A, 0xFF594968, 0xFF99606A
        }, new float[] { 0, .46f, .68f, .84f }, Shader.TileMode.CLAMP);
        glow = new RadialGradient(sunX, sunY, radius * 6,
                0x66FF9877, 0x00FF9877, Shader.TileMode.CLAMP);
        slope = new LinearGradient(0, 650, 0, 1000,
                0xFF744258, 0xFF292746, Shader.TileMode.CLAMP);
    }

    @Override protected void onDraw(Canvas canvas) {
        paint.setShader(sky);
        canvas.drawPaint(paint);
        paint.setShader(glow);
        canvas.drawPaint(paint);
        paint.setShader(null);
        paint.setColor(0xFFE99885);
        canvas.drawCircle(sunX, sunY, radius, paint);

        // The ridges fill the lower part of either orientation. Keep the sun circular above them.
        canvas.scale(getWidth() / 1000f, getHeight() / 1000f);
        paint.setColor(0xFF594763);
        ridge.moveTo(0, 730);
        ridge.cubicTo(95, 714, 110, 612, 180, 680);
        ridge.cubicTo(250, 751, 245, 679, 315, 730);
        ridge.cubicTo(450, 838, 487, 690, 565, 738);
        ridge.cubicTo(730, 844, 862, 630, 1000, 706);
        fillRidge(canvas);

        paint.setShader(slope);
        ridge.moveTo(0, 834);
        ridge.cubicTo(260, 730, 300, 1030, 594, 823);
        ridge.cubicTo(690, 760, 718, 774, 775, 671);
        ridge.cubicTo(798, 630, 807, 713, 832, 669);
        ridge.cubicTo(873, 585, 861, 720, 1000, 768);
        fillRidge(canvas);

        paint.setShader(null);
        paint.setColor(0xFF312E4E);
        ridge.moveTo(0, 853);
        ridge.cubicTo(226, 950, 276, 705, 418, 813);
        ridge.cubicTo(658, 981, 752, 924, 1000, 774);
        fillRidge(canvas);

        paint.setColor(0xFF191E37);
        ridge.moveTo(0, 807);
        ridge.cubicTo(203, 831, 327, 1026, 633, 923);
        ridge.cubicTo(795, 870, 869, 932, 1000, 870);
        fillRidge(canvas);
    }

    private void fillRidge(Canvas canvas) {
        ridge.lineTo(1000, 1000);
        ridge.lineTo(0, 1000);
        ridge.close();
        canvas.drawPath(ridge, paint);
        ridge.rewind();
    }
}
