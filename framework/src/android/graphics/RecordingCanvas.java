package android.graphics;

import java.util.ArrayList;

public final class RecordingCanvas extends BaseRecordingCanvas {
    /** Nodes drawn here and where in the list, so that later changes of theirs show. */
    final ArrayList<Integer> at = new ArrayList<>();
    final ArrayList<RenderNode> nodes = new ArrayList<>();
    RecordingCanvas(RenderNode n, int w, int h) { size(w, h); }
    @Override public boolean isHardwareAccelerated() { return true; }
    @Override public void drawRenderNode(RenderNode n) { at.add(finish().length); nodes.add(n); }
    public void enableZ() {}
    public void disableZ() {}
    public int getMaximumBitmapWidth() { return 16384; }
    public int getMaximumBitmapHeight() { return 16384; }
}
