package android.animation;

import android.content.Context;
import android.content.res.Resources;
import android.content.res.TypedArray;
import android.content.res.XmlResourceParser;
import android.view.animation.AnimationUtils;
import java.util.ArrayList;
import java.util.List;
import org.xmlpull.v1.XmlPullParser;

/** Animators from XML. Keyframes and paths are not read. */
public class AnimatorInflater {
    private static final int[] A = {android.R.attr.propertyName, android.R.attr.valueFrom, android.R.attr.valueTo, android.R.attr.valueType, android.R.attr.duration, android.R.attr.startOffset, android.R.attr.repeatCount, android.R.attr.repeatMode, android.R.attr.interpolator, android.R.attr.ordering};
    public static Animator loadAnimator(Context c, int id) { return loadAnimator(c.getResources(), c.getTheme(), id); }
    public static Animator loadAnimator(Resources r, Resources.Theme t, int id) {
        try (XmlResourceParser p = r.getXml(id)) {
            while (p.next() != XmlPullParser.START_TAG) if (p.getEventType() == XmlPullParser.END_DOCUMENT) throw new Resources.NotFoundException("no animator in " + id);
            return read(r, t == null ? r.newTheme() : t, p);
        }
    }
    public static StateListAnimator loadStateListAnimator(Context c, int id) {
        StateListAnimator s = new StateListAnimator();
        try (XmlResourceParser p = c.getResources().getXml(id)) {
            int[] spec = null;
            for (int e; (e = p.next()) != XmlPullParser.END_DOCUMENT; ) {
                if (e != XmlPullParser.START_TAG) continue;
                if (p.getName().equals("item")) {
                    spec = states(p);
                    int ref = p.getAttributeResourceValue("http://schemas.android.com/apk/res/android", "animation", 0);
                    if (ref != 0) { s.addState(spec, loadAnimator(c, ref)); spec = null; }
                } else if (spec != null) { s.addState(spec, read(c.getResources(), c.getTheme(), p)); spec = null; }
            }
        }
        return s;
    }
    private static int[] states(XmlResourceParser p) {
        List<Integer> l = new ArrayList<>();
        for (int i = 0; i < p.getAttributeCount(); i++) {
            int id = p.getAttributeNameResource(i);
            if (id != 0 && id != android.R.attr.animation) l.add(p.getAttributeBooleanValue(p.getAttributeNamespace(i), p.getAttributeName(i), false) ? id : -id);
        }
        return l.stream().mapToInt(x -> x).toArray();
    }
    private static Animator read(Resources r, Resources.Theme t, XmlResourceParser p) {
        TypedArray a = t.obtainStyledAttributes(p, A, 0, 0);
        int depth = p.getDepth();
        if (p.getName().equals("set")) {
            AnimatorSet s = new AnimatorSet();
            List<Animator> kids = new ArrayList<>();
            for (int e; (e = p.next()) != XmlPullParser.END_DOCUMENT && !(e == XmlPullParser.END_TAG && p.getDepth() <= depth); ) if (e == XmlPullParser.START_TAG) kids.add(read(r, t, p));
            if (a.getInt(9, 0) == 1) s.playSequentially(kids); else s.playTogether(kids);
            return s;
        }
        ValueAnimator v;
        String prop = a.getString(0);
        if (p.getName().equals("objectAnimator")) { ObjectAnimator o = new ObjectAnimator(); if (prop != null) o.setPropertyName(prop); v = o; } else v = new ValueAnimator();
        int type = a.getInt(3, 0);
        android.util.TypedValue to = a.peekValue(2);
        boolean colors = type == 3 || to != null && to.isColorType();
        if (colors || type == 1) {
            int x = colors ? a.getColor(2, 0) : whole(a, 2);
            if (a.hasValue(1)) v.setIntValues(colors ? a.getColor(1, 0) : whole(a, 1), x); else v.setIntValues(x);
            if (colors) v.setEvaluator(new ArgbEvaluator());
        } else if (to != null || a.hasValue(1)) {
            if (a.hasValue(1) && to != null) v.setFloatValues(real(a, 1), real(a, 2)); else v.setFloatValues(real(a, to != null ? 2 : 1));
        }
        v.setDuration(a.getInt(4, 300));
        v.setStartDelay(a.getInt(5, 0));
        v.setRepeatCount(a.getInt(6, 0));
        v.setRepeatMode(a.getInt(7, ValueAnimator.RESTART));
        int in = a.getResourceId(8, 0);
        if (in != 0) v.setInterpolator(AnimationUtils.loadInterpolator(android.app.ActivityThread.currentApplication(), in));
        while (!(p.getEventType() == XmlPullParser.END_TAG && p.getDepth() <= depth) && p.getEventType() != XmlPullParser.END_DOCUMENT) p.next();
        return v;
    }
    private static boolean dim(TypedArray a, int i) { android.util.TypedValue v = a.peekValue(i); return v != null && v.type == android.util.TypedValue.TYPE_DIMENSION; }
    private static float real(TypedArray a, int i) { return dim(a, i) ? a.getDimension(i, 0) : a.getFloat(i, 0); }
    private static int whole(TypedArray a, int i) { return dim(a, i) ? (int) a.getDimension(i, 0) : a.getInt(i, 0); }
}
