package android.widget;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.util.SparseBooleanArray;
import android.view.View;
import android.view.ViewGroup;
import java.util.TreeSet;

/** Choices, scroll events and settings that lists share. */
public abstract class AbsListView extends AdapterView<ListAdapter> implements Filter.FilterListener {
    public static final int CHOICE_MODE_NONE = 0, CHOICE_MODE_SINGLE = 1, CHOICE_MODE_MULTIPLE = 2, CHOICE_MODE_MULTIPLE_MODAL = 3;
    public static final int TRANSCRIPT_MODE_DISABLED = 0, TRANSCRIPT_MODE_NORMAL = 1, TRANSCRIPT_MODE_ALWAYS_SCROLL = 2;
    public interface OnScrollListener {
        int SCROLL_STATE_IDLE = 0, SCROLL_STATE_TOUCH_SCROLL = 1, SCROLL_STATE_FLING = 2;
        void onScrollStateChanged(AbsListView v, int state);
        void onScroll(AbsListView v, int first, int visible, int total);
    }
    public interface RecyclerListener { void onMovedToScrapHeap(View v); }
    public interface MultiChoiceModeListener extends android.view.ActionMode.Callback { void onItemCheckedStateChanged(android.view.ActionMode m, int i, long id, boolean c); }
    public static class LayoutParams extends ViewGroup.LayoutParams {
        public LayoutParams(Context c, AttributeSet a) { super(c, a); }
        public LayoutParams(int w, int h) { super(w, h); }
        public LayoutParams(int w, int h, int type) { super(w, h); }
        public LayoutParams(ViewGroup.LayoutParams p) { super(p.width, p.height); }
    }
    int choice, transcript, cacheColor, scrollState;
    boolean stackFromBottom, selectorOnTop, fast, fastAlways, scrollingCache = true, textFilter, smoothBar = true;
    final TreeSet<Integer> checked = new TreeSet<>();
    OnScrollListener onScroll;
    RecyclerListener recycler;
    Drawable selector;
    public AbsListView(Context c) { this(c, null); }
    public AbsListView(Context c, AttributeSet a) { this(c, a, 0); }
    public AbsListView(Context c, AttributeSet a, int d) { super(c, a, d); }
    public AbsListView(Context c, AttributeSet a, int d, int r) { this(c, a, d); }

    public void setChoiceMode(int m) { choice = m; }
    public int getChoiceMode() { return choice; }
    public void setItemChecked(int i, boolean c) {
        if (choice == CHOICE_MODE_NONE) return;
        if (choice == CHOICE_MODE_SINGLE) checked.clear();
        if (c) checked.add(i); else checked.remove(i);
        requestLayout();
    }
    public void clearChoices() { checked.clear(); }
    public boolean isItemChecked(int i) { return checked.contains(i); }
    public int getCheckedItemPosition() { return choice != CHOICE_MODE_SINGLE || checked.isEmpty() ? INVALID_POSITION : checked.first(); }
    public int getCheckedItemCount() { return checked.size(); }
    public SparseBooleanArray getCheckedItemPositions() {
        if (choice == CHOICE_MODE_NONE) return null;
        SparseBooleanArray r = new SparseBooleanArray();
        for (int i : checked) r.put(i, true);
        return r;
    }
    public long[] getCheckedItemIds() { return getAdapter() == null ? new long[0] : checked.stream().mapToLong(i -> getAdapter().getItemId(i)).toArray(); }
    public void setMultiChoiceModeListener(MultiChoiceModeListener l) {}

    public void setOnScrollListener(OnScrollListener l) { onScroll = l; scrolled(); }
    void scrolled() { if (onScroll != null) onScroll.onScroll(this, getFirstVisiblePosition(), getChildCount(), getCount()); }
    void state(int s) {
        if (s == scrollState) return;
        scrollState = s;
        if (onScroll != null) onScroll.onScrollStateChanged(this, s);
    }
    public void setRecyclerListener(RecyclerListener l) { recycler = l; }
    public abstract void setSelectionFromTop(int i, int y);
    public void smoothScrollToPosition(int i) { setSelection(i); }
    public void smoothScrollToPosition(int i, int bound) { setSelection(i); }
    public void smoothScrollToPositionFromTop(int i, int y) { setSelectionFromTop(i, y); }
    public void smoothScrollToPositionFromTop(int i, int y, int ms) { setSelectionFromTop(i, y); }
    public void smoothScrollBy(int d, int ms) { scrollListBy(d); }
    public abstract void scrollListBy(int d);
    public boolean canScrollList(int d) { return canScrollVertically(d); }
    public abstract int pointToPosition(int x, int y);
    public long pointToRowId(int x, int y) { int i = pointToPosition(x, y); return i < 0 ? INVALID_ROW_ID : getAdapter().getItemId(i); }
    public void invalidateViews() { requestLayout(); invalidate(); }
    public View getSelectedView() { return null; }

    public void setSelector(int r) { setSelector(r == 0 ? null : getContext().getDrawable(r)); }
    public void setSelector(Drawable d) { selector = d; }
    public Drawable getSelector() { return selector; }
    public void setDrawSelectorOnTop(boolean b) { selectorOnTop = b; }
    public boolean isDrawSelectorOnTop() { return selectorOnTop; }
    public void setCacheColorHint(int c) { cacheColor = c; }
    public int getCacheColorHint() { return cacheColor; }
    public void setFastScrollEnabled(boolean b) { fast = b; }
    public boolean isFastScrollEnabled() { return fast; }
    public void setFastScrollAlwaysVisible(boolean b) { fastAlways = b; }
    public boolean isFastScrollAlwaysVisible() { return fast && fastAlways; }
    public void setFastScrollStyle(int s) {}
    public void setSmoothScrollbarEnabled(boolean b) { smoothBar = b; }
    public boolean isSmoothScrollbarEnabled() { return smoothBar; }
    public void setScrollingCacheEnabled(boolean b) { scrollingCache = b; }
    public boolean isScrollingCacheEnabled() { return scrollingCache; }
    public void setTextFilterEnabled(boolean b) { textFilter = b; }
    public boolean isTextFilterEnabled() { return textFilter; }
    public void setTranscriptMode(int m) { transcript = m; }
    public int getTranscriptMode() { return transcript; }
    public void setStackFromBottom(boolean b) { stackFromBottom = b; }
    public boolean isStackFromBottom() { return stackFromBottom; }
    public void setFriction(float f) {}
    public void setVelocityScale(float f) {}
    public void setScrollIndicators(View up, View down) {}
    public int getListPaddingTop() { return getPaddingTop(); }
    public int getListPaddingBottom() { return getPaddingBottom(); }
    public int getListPaddingLeft() { return getPaddingLeft(); }
    public int getListPaddingRight() { return getPaddingRight(); }
    public boolean hasTextFilter() { return false; }
    public void clearTextFilter() {}
    public void setFilterText(String s) {}
    public CharSequence getTextFilter() { return null; }
    public void onFilterComplete(int n) {}
    @Override protected ViewGroup.LayoutParams generateDefaultLayoutParams() { return new LayoutParams(-1, -2, 0); }
    @Override protected ViewGroup.LayoutParams generateLayoutParams(ViewGroup.LayoutParams p) { return new LayoutParams(p); }
    @Override public ViewGroup.LayoutParams generateLayoutParams(AttributeSet a) { return new LayoutParams(getContext(), a); }
    @Override protected boolean checkLayoutParams(ViewGroup.LayoutParams p) { return p instanceof LayoutParams; }
}
