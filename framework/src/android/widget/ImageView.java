package android.widget;

import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.TypedArray;
import android.graphics.*;
import android.graphics.drawable.*;
import android.util.AttributeSet;
import android.view.View;

public class ImageView extends View {
    public enum ScaleType { MATRIX, FIT_XY, FIT_START, FIT_CENTER, FIT_END, CENTER, CENTER_CROP, CENTER_INSIDE }
    private static final int[] A = {android.R.attr.src, android.R.attr.scaleType, android.R.attr.adjustViewBounds, android.R.attr.tint};
    private Drawable d;
    private ScaleType st = ScaleType.FIT_CENTER;
    private boolean adjust;
    private Matrix matrix = new Matrix();
    private ColorStateList tint;
    public ImageView(Context c) { super(c); }
    public ImageView(Context c, AttributeSet a, int d, int r) { this(c, a, d); }
    public ImageView(Context c, AttributeSet a) { this(c, a, 0); }
    public ImageView(Context c, AttributeSet set, int def) {
        super(c, set, def);
        TypedArray a = c.obtainStyledAttributes(set, A, def, 0);
        st = ScaleType.values()[a.getInt(1, 3)];
        adjust = a.getBoolean(2, false);
        tint = a.getColorStateList(3);
        setImageDrawable(a.getDrawable(0));
    }
    public Drawable getDrawable() { return d; }
    public void setImageDrawable(Drawable x) {
        d = x;
        if (d != null) { d.setCallback(this); d.setState(getDrawableState()); if (tint != null) d.setTintList(tint); }
        requestLayout();
        invalidate();
    }
    public void setImageResource(int id) { setImageDrawable(id == 0 ? null : getContext().getDrawable(id)); }
    public void setImageBitmap(Bitmap b) { setImageDrawable(b == null ? null : new BitmapDrawable(b)); }
    public void setScaleType(ScaleType s) { st = s; invalidate(); }
    public ScaleType getScaleType() { return st; }
    public void setAdjustViewBounds(boolean b) { adjust = b; requestLayout(); }
    public void setImageMatrix(Matrix m) { matrix = m; invalidate(); }
    public Matrix getImageMatrix() { return matrix; }
    public void setImageTintList(ColorStateList c) { tint = c; if (d != null) d.setTintList(c); invalidate(); }
    public void setColorFilter(int c) { setImageTintList(ColorStateList.valueOf(c)); }
    public void setColorFilter(int c, PorterDuff.Mode m) { setColorFilter(c); }
    public void clearColorFilter() { setImageTintList(null); }
    public void setImageAlpha(int a) { if (d != null) d.setAlpha(a); invalidate(); }
    @Override protected void drawableStateChanged() { super.drawableStateChanged(); if (d != null && d.isStateful()) d.setState(getDrawableState()); }
    @Override protected void onMeasure(int w, int h) {
        int iw = d == null ? 0 : Math.max(0, d.getIntrinsicWidth()), ih = d == null ? 0 : Math.max(0, d.getIntrinsicHeight()), pw = getPaddingLeft() + getPaddingRight(), ph = getPaddingTop() + getPaddingBottom();
        int mw = resolveSize(Math.max(iw + pw, getSuggestedMinimumWidth()), w), mh = resolveSize(Math.max(ih + ph, getSuggestedMinimumHeight()), h);
        if (adjust && iw > 0 && ih > 0) {
            if (MeasureSpec.getMode(h) != MeasureSpec.EXACTLY) mh = resolveSize((mw - pw) * ih / iw + ph, h);
            if (MeasureSpec.getMode(w) != MeasureSpec.EXACTLY) mw = resolveSize((mh - ph) * iw / ih + pw, w);
        }
        if (MeasureSpec.getMode(w) != MeasureSpec.EXACTLY) mw = Math.min(mw, maxW);
        if (MeasureSpec.getMode(h) != MeasureSpec.EXACTLY) mh = Math.min(mh, maxH);
        setMeasuredDimension(mw, mh);
    }
    @Override protected void onDraw(Canvas c) {
        if (d == null) return;
        int vw = getWidth() - getPaddingLeft() - getPaddingRight(), vh = getHeight() - getPaddingTop() - getPaddingBottom(), iw = d.getIntrinsicWidth(), ih = d.getIntrinsicHeight();
        // As Android: a drawable with a size keeps it and the canvas is scaled (drawables that paint
        // a bitmap 1:1 with a shader rely on that); one without fills the view.
        boolean fill = iw <= 0 || ih <= 0 || st == ScaleType.FIT_XY;
        if (fill) { iw = vw; ih = vh; }
        float kx = vw / (float) Math.max(1, iw), ky = vh / (float) Math.max(1, ih), k = switch (st) {
            case FIT_START, FIT_CENTER, FIT_END -> Math.min(kx, ky);
            case CENTER_CROP -> Math.max(kx, ky);
            case CENTER_INSIDE -> Math.min(1, Math.min(kx, ky));
            default -> 1;
        };
        float w = iw * k, h = ih * k, pos = st == ScaleType.FIT_START || st == ScaleType.MATRIX ? 0 : st == ScaleType.FIT_END ? 1 : .5f;
        c.save();
        c.clipRect(getPaddingLeft(), getPaddingTop(), getPaddingLeft() + vw, getPaddingTop() + vh);
        c.translate(getPaddingLeft() + (vw - w) * pos, getPaddingTop() + (vh - h) * pos);
        if (st == ScaleType.MATRIX) c.concat(matrix);
        if (fill || k == 1) d.setBounds(0, 0, Math.round(w), Math.round(h));
        else { c.scale(k, k); d.setBounds(0, 0, iw, ih); }
        d.draw(c);
        c.restore();
    }
    public ColorStateList getImageTintList() { return tint; }
    public void setColorFilter(ColorFilter f) { if (d != null) d.setColorFilter(f); invalidate(); }
    public void setImageLevel(int l) { if (d != null) d.setLevel(l); invalidate(); }
    public void setAlpha(int a) { setImageAlpha(a); }
    public int getImageAlpha() { return 255; }
    public boolean getAdjustViewBounds() { return adjust; }
    public void setImageURI(android.net.Uri u) { try { setImageBitmap(u == null ? null : BitmapFactory.decodeStream(getContext().getContentResolver().openInputStream(u))); } catch (java.io.FileNotFoundException e) { setImageDrawable(null); } }
    private int maxW = Integer.MAX_VALUE, maxH = Integer.MAX_VALUE;
    public int getMaxWidth() { return maxW; }
    public int getMaxHeight() { return maxH; }
    public void setMaxWidth(int n) { maxW = n; requestLayout(); }
    public void setMaxHeight(int n) { maxH = n; requestLayout(); }
    public void setImageTintMode(PorterDuff.Mode m) {}
    public void setImageState(int[] s, boolean merge) { if (d != null) d.setState(s); }
    public ColorFilter getColorFilter() { return d == null ? null : d.getColorFilter(); }
}
