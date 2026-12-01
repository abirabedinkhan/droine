package android.view;

import android.graphics.Rect;
import android.graphics.SurfaceTexture;
import android.os.Parcel;
import android.os.Parcelable;
import java.io.Closeable;
import java.util.ArrayList;
import java.util.List;

/** A layer that pictures go to. A layer with a buffer keeps its pictures in a SurfaceTexture; a
 *  SurfaceView shows the layers placed under its own one, in layer order. */
public final class SurfaceControl implements Parcelable {
    private final String name;
    /** The SurfaceView this is the layer of, or null. */
    final SurfaceView view;
    private SurfaceTexture texture;
    private int width = 1, height = 1, layer;
    private boolean visible = true, released;
    private SurfaceControl parent;
    private final List<SurfaceControl> children = new ArrayList<>();

    SurfaceControl(String name, SurfaceView view) { this.name = name; this.view = view; }

    public boolean isValid() { return !released; }
    public void release() {
        released = true;
        synchronized (this) { if (texture != null) texture.release(); texture = null; }
    }
    @Override public String toString() { return "SurfaceControl(" + name + ")"; }

    /** The pictures of this layer: made on first use. */
    synchronized SurfaceTexture texture() {
        if (texture == null && !released) {
            texture = new SurfaceTexture(false);
            texture.setDefaultBufferSize(width, height);
            SurfaceView v = shownBy();
            if (v != null) texture.hostShown(v::postInvalidate);
        }
        return texture;
    }
    /** The SurfaceView whose layer this is under, if it is shown at all. */
    SurfaceView shownBy() {
        for (SurfaceControl c = this; c != null; c = c.parent) {
            if (!c.visible || c.released) return null;
            if (c.view != null) return c.view;
        }
        return null;
    }
    /** The layers under this one with pictures, back to front. */
    void collect(List<SurfaceTexture> out) {
        List<SurfaceControl> l;
        synchronized (children) { l = new ArrayList<>(children); }
        l.sort((a, b) -> Integer.compare(a.layer, b.layer));
        for (SurfaceControl c : l) {
            if (!c.visible || c.released) continue;
            SurfaceTexture t;
            synchronized (c) { t = c.texture; }
            if (t != null && !t.isReleased()) out.add(t);
            c.collect(out);
        }
    }
    private void reparent(SurfaceControl p) {
        if (parent != null) synchronized (parent.children) { parent.children.remove(this); }
        parent = p;
        if (p != null) synchronized (p.children) { p.children.add(this); }
        shown();
    }
    /** Points the pictures of this layer and those under it at whoever shows them now. */
    private void shown() {
        SurfaceView v = shownBy();
        synchronized (this) { if (texture != null) texture.hostShown(v == null ? null : v::postInvalidate); }
        List<SurfaceControl> l;
        synchronized (children) { l = new ArrayList<>(children); }
        for (SurfaceControl c : l) c.shown();
        if (v != null) v.postInvalidate();
    }

    public int describeContents() { return 0; }
    public void writeToParcel(Parcel p, int f) {}
    public static final Parcelable.Creator<SurfaceControl> CREATOR = new Parcelable.Creator<>() {
        public SurfaceControl createFromParcel(Parcel p) { return new SurfaceControl("parcel", null); }
        public SurfaceControl[] newArray(int n) { return new SurfaceControl[n]; }
    };

    public static final class Builder {
        private String name = "";
        private int w, h;
        private boolean hidden;
        private SurfaceControl parent;
        public Builder() {}
        public Builder setName(String n) { name = n; return this; }
        public Builder setBufferSize(int x, int y) {
            if (x < 0 || y < 0) throw new IllegalArgumentException("width and height must be positive");
            w = x; h = y; return this;
        }
        public Builder setFormat(int f) { return this; }
        public Builder setOpaque(boolean b) { return this; }
        public Builder setHidden(boolean b) { hidden = b; return this; }
        public Builder setParent(SurfaceControl p) { parent = p; return this; }
        public Builder setCallsite(String s) { return this; }
        public Builder setContainerLayer() { return this; }
        public Builder setEffectLayer() { return this; }
        public SurfaceControl build() {
            SurfaceControl c = new SurfaceControl(name, null);
            c.width = Math.max(1, w);
            c.height = Math.max(1, h);
            c.visible = !hidden;
            if (parent != null) c.reparent(parent);
            return c;
        }
    }

    /** Changes to layers, made together by apply(). */
    public static class Transaction implements Closeable, Parcelable {
        private final List<Runnable> steps = new ArrayList<>();
        public Transaction() {}
        private Transaction add(Runnable r) { synchronized (steps) { steps.add(r); } return this; }
        public void apply() {
            List<Runnable> l;
            synchronized (steps) { l = new ArrayList<>(steps); steps.clear(); }
            for (Runnable r : l) r.run();
        }
        public void close() { synchronized (steps) { steps.clear(); } }
        public Transaction merge(Transaction t) {
            if (t == null || t == this) return this;
            List<Runnable> l;
            synchronized (t.steps) { l = new ArrayList<>(t.steps); t.steps.clear(); }
            synchronized (steps) { steps.addAll(l); }
            return this;
        }
        public Transaction reparent(SurfaceControl c, SurfaceControl p) { return add(() -> c.reparent(p)); }
        public Transaction remove(SurfaceControl c) { return add(() -> { c.reparent(null); c.release(); }); }
        public Transaction setVisibility(SurfaceControl c, boolean v) { return add(() -> { c.visible = v; c.shown(); }); }
        public Transaction show(SurfaceControl c) { return setVisibility(c, true); }
        public Transaction hide(SurfaceControl c) { return setVisibility(c, false); }
        public Transaction setLayer(SurfaceControl c, int z) { return add(() -> { c.layer = z; c.shown(); }); }
        public Transaction setBufferSize(SurfaceControl c, int w, int h) {
            return add(() -> {
                c.width = Math.max(1, w);
                c.height = Math.max(1, h);
                synchronized (c) { if (c.texture != null) c.texture.setDefaultBufferSize(c.width, c.height); }
            });
        }
        // Placement, effects and colour handling: the layer fills its SurfaceView.
        public Transaction setPosition(SurfaceControl c, float x, float y) { return this; }
        public Transaction setGeometry(SurfaceControl c, Rect src, Rect dst, int orientation) { return this; }
        public Transaction setCrop(SurfaceControl c, Rect r) { return this; }
        public Transaction setMatrix(SurfaceControl c, float a, float b, float d, float e) { return this; }
        public Transaction setAlpha(SurfaceControl c, float a) { return this; }
        public Transaction setCornerRadius(SurfaceControl c, float r) { return this; }
        public Transaction setDataSpace(SurfaceControl c, int d) { return this; }
        public Transaction setOpaque(SurfaceControl c, boolean b) { return this; }
        public Transaction setFrameRate(SurfaceControl c, float f, int a, int b) { return this; }
        public Transaction setFrameRate(SurfaceControl c, float f, int a) { return this; }
        public Transaction clearFrameRate(SurfaceControl c) { return this; }
        public Transaction setDesiredHdrHeadroom(SurfaceControl c, float h) { return this; }
        public Transaction setExtendedRangeBrightness(SurfaceControl c, float a, float b) { return this; }
        public Transaction setDamageRegion(SurfaceControl c, android.graphics.Region r) { return this; }
        public Transaction addTransactionCommittedListener(java.util.concurrent.Executor e, Runnable l) { return this; }
        /** Hardware buffers cannot be shown here; the buffer is handed back at once. */
        public Transaction setBuffer(SurfaceControl c, android.hardware.HardwareBuffer b, android.hardware.SyncFence f, java.util.function.Consumer<android.hardware.SyncFence> done) {
            if (done != null) add(() -> done.accept(null));
            return this;
        }
        public Transaction setBuffer(SurfaceControl c, android.hardware.HardwareBuffer b, android.hardware.SyncFence f) { return this; }
        public Transaction setBuffer(SurfaceControl c, android.hardware.HardwareBuffer b) { return this; }
        public int describeContents() { return 0; }
        public void writeToParcel(Parcel p, int f) {}
        public static final Parcelable.Creator<Transaction> CREATOR = new Parcelable.Creator<>() {
            public Transaction createFromParcel(Parcel p) { return new Transaction(); }
            public Transaction[] newArray(int n) { return new Transaction[n]; }
        };
    }
}
