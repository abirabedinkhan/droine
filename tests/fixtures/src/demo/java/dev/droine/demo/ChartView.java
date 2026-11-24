package dev.droine.demo;

import android.content.Context;
import android.graphics.*;
import android.util.AttributeSet;
import android.view.View;

public class ChartView extends View {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    public ChartView(Context c, AttributeSet a) { super(c, a); }
    @Override protected void onDraw(Canvas c) {
        float[] v = {0.3f, 0.7f, 0.5f, 0.9f, 0.4f, 0.65f};
        float w = getWidth() / (float) v.length;
        for (int i = 0; i < v.length; i++) {
            p.setColor(Color.HSVToColor(new float[] {i * 60f, 0.6f, 0.85f}));
            c.drawRoundRect(i * w + 6, getHeight() * (1 - v[i]), (i + 1) * w - 6, getHeight(), 8, 8, p);
        }
    }
}
