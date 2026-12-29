package io.github.satyanshs.digitaldiary;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Bundle;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.ViewCompat;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat;
import androidx.customview.widget.ExploreByTouchHelper;

import com.google.android.material.color.MaterialColors;

import java.util.Collections;
import java.util.List;

/**
 * A bar chart for Statistics, for any number of bars. A tap, or a finger moving sideways, chooses
 * a bar; the screen then shows its value as text. Names under the bars are left out regularly
 * when there is no room for all. Colours come from the theme. For TalkBack and the keyboard each
 * bar is an element of its own.
 */
public class StatsBarChartView extends View {

  /** One bar. */
  static final class Bar {
    /** Short name under the bar. */
    @NonNull final String name;
    /** Read by TalkBack: full name and value. */
    @NonNull final String description;
    /** Negative = nothing to show here, a gap. */
    final double value;
    /** The value above the bar. */
    @NonNull final String valueText;
    /** Drawn in the strong colour; the others are grey. */
    final boolean strong;

    Bar(@NonNull String name, @NonNull String description, double value, @NonNull String valueText,
        boolean strong) {
      this.name = name;
      this.description = description;
      this.value = value;
      this.valueText = valueText;
      this.strong = strong;
    }
  }

  interface OnBarChosenListener {
    void onBarChosen(int index);
  }

  private static final int BAR_AREA_DP = 96;

  private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint mText = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final RectF mRect = new RectF();
  private final float mDensity;
  private final int mStrongColor, mOtherColor, mLineColor, mChosenColor, mTextColor, mChosenTextColor;
  private final Bars mHelper;
  private final int mTouchSlop;

  private List<Bar> mBars = Collections.emptyList();
  private double mMax;
  private int mChosen = -1;
  private float mBarArea;
  private boolean mShowValues = true, mShowNames = true;
  @Nullable private OnBarChosenListener mListener;
  private float mDownX;
  private boolean mMoving;

  public StatsBarChartView(@NonNull Context context) {
    this(context, null);
  }

  public StatsBarChartView(@NonNull Context context, @Nullable AttributeSet attrs) {
    super(context, attrs);
    mDensity = getResources().getDisplayMetrics().density;
    mBarArea = BAR_AREA_DP * mDensity;
    mStrongColor = MaterialColors.getColor(this, androidx.appcompat.R.attr.colorPrimary);
    mOtherColor = MaterialColors.getColor(this, com.google.android.material.R.attr.colorOutline);
    mLineColor = MaterialColors.getColor(this, com.google.android.material.R.attr.colorOutlineVariant);
    mChosenColor = MaterialColors.getColor(this,
        com.google.android.material.R.attr.colorPrimaryContainer);
    mChosenTextColor = MaterialColors.getColor(this,
        com.google.android.material.R.attr.colorOnPrimaryContainer);
    mTextColor = MaterialColors.getColor(this,
        com.google.android.material.R.attr.colorOnSurfaceVariant);
    mText.setTextAlign(Paint.Align.CENTER);
    mText.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 11,
        getResources().getDisplayMetrics()));
    mTouchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
    mHelper = new Bars();
    ViewCompat.setAccessibilityDelegate(this, mHelper);
    setFocusable(true);
  }

  /**
   * @param max    the value of a bar of full height; 0 = the largest of {@code bars}
   * @param chosen index of the chosen bar, or -1
   */
  void setBars(@NonNull List<Bar> bars, double max, int chosen) {
    mBars = bars;
    mMax = max;
    if (max <= 0) for (Bar bar : bars) mMax = Math.max(mMax, bar.value);
    mChosen = chosen < bars.size() ? chosen : -1;
    mHelper.invalidateRoot();
    invalidate();
  }

  void setChosen(int index) {
    if (index == mChosen) return;
    int before = mChosen;
    mChosen = index;
    if (before >= 0) mHelper.invalidateVirtualView(before);
    if (index >= 0) mHelper.invalidateVirtualView(index);
    invalidate();
  }

  void setOnBarChosenListener(@Nullable OnBarChosenListener listener) {
    mListener = listener;
  }

  /** For the lines of a chart with several: lower, and without texts of its own. */
  void setCompact(int barAreaDp, boolean showNames) {
    mBarArea = barAreaDp * mDensity;
    mShowValues = false;
    mShowNames = showNames;
    requestLayout();
  }

  // --- Drawing -----------------------------------------------------------------------------------

  @Override
  protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
    float height = getPaddingTop() + getPaddingBottom() + mBarArea
        + (mShowValues ? textHeight() : 0) + (mShowNames ? textHeight() : 0);
    setMeasuredDimension(getDefaultSize(getSuggestedMinimumWidth(), widthMeasureSpec),
        resolveSize((int) Math.ceil(height), heightMeasureSpec));
  }

  private float textHeight() {
    return mText.getFontSpacing() + 4 * mDensity;
  }

  private float slot() {
    return (getWidth() - getPaddingLeft() - getPaddingRight()) / (float) Math.max(1, mBars.size());
  }

  /** Left edge of the space of a bar; from the right in languages written that way. */
  private float left(int index) {
    int place = getLayoutDirection() == LAYOUT_DIRECTION_RTL ? mBars.size() - 1 - index : index;
    return getPaddingLeft() + place * slot();
  }

  @Override
  protected void onDraw(@NonNull Canvas canvas) {
    super.onDraw(canvas);
    if (mBars.isEmpty()) return;
    float slot = slot();
    float gap = Math.max(1, Math.min(slot * 0.2f, 6 * mDensity));
    float barWidth = Math.max(1, Math.min(slot - gap, 40 * mDensity));
    float top = getPaddingTop() + (mShowValues ? textHeight() : 0);
    float bottom = getHeight() - getPaddingBottom() - (mShowNames ? textHeight() : 0);
    float radius = Math.min(barWidth / 3, 4 * mDensity);

    if (mChosen >= 0) {
      mPaint.setColor(mChosenColor);
      float left = left(mChosen);
      mRect.set(left, getPaddingTop(), left + slot, getHeight() - getPaddingBottom());
      canvas.drawRoundRect(mRect, radius, radius, mPaint);
    }
    if (mBarArea > 0) {
      mPaint.setColor(mLineColor);
      canvas.drawRect(getPaddingLeft(), bottom - mDensity, getWidth() - getPaddingRight(), bottom, mPaint);
    }

    float widestName = 0, widestValue = 0;
    for (Bar bar : mBars) {
      widestName = Math.max(widestName, mText.measureText(bar.name));
      widestValue = Math.max(widestValue, mText.measureText(bar.valueText));
    }
    int every = namesEvery(widestName, slot, 4 * mDensity);
    boolean allValues = widestValue + 2 * mDensity <= slot;

    for (int i = 0; i < mBars.size(); i++) {
      Bar bar = mBars.get(i);
      float centre = left(i) + slot / 2;
      float barTop = bottom;
      if (bar.value > 0 && mMax > 0) {
        barTop = bottom - Math.max(3 * mDensity, (float) ((bottom - top) * Math.min(1, bar.value / mMax)));
        mPaint.setColor(bar.strong ? mStrongColor : mOtherColor);
        mRect.set(centre - barWidth / 2, barTop, centre + barWidth / 2, bottom);
        canvas.drawRoundRect(mRect, radius, radius, mPaint);
      }
      mText.setTypeface(i == mChosen ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
      mText.setColor(i == mChosen ? mChosenTextColor : mTextColor);
      if (mShowValues && bar.value >= 0 && (allValues || i == mChosen)) {
        drawText(canvas, bar.valueText, centre, barTop - 4 * mDensity);
      }
      if (mShowNames && i % every == 0) {
        drawText(canvas, bar.name, centre, getHeight() - getPaddingBottom() - mText.descent());
      }
    }
    mText.setTypeface(Typeface.DEFAULT);
  }

  /** Draws centred text, moved so that it is not cut off at the sides. */
  private void drawText(@NonNull Canvas canvas, @NonNull String text, float centre, float baseline) {
    float half = mText.measureText(text) / 2;
    float x = Math.max(half, Math.min(getWidth() - half, centre));
    canvas.drawText(text, x, baseline, mText);
  }

  /** Every how many bars there is room for a name: 1 = under each. */
  static int namesEvery(float widestName, float slot, float space) {
    if (slot <= 0) return 1;
    int every = Math.max(1, (int) Math.ceil((widestName + space) / slot));
    return every > 2 && every < 5 ? 5 : every; // 1, 6, 11 reads better than 1, 4, 7
  }

  // --- Touch, keyboard and TalkBack ----------------------------------------------------------------

  private int barAt(float x) {
    float slot = slot();
    if (mBars.isEmpty() || slot <= 0) return -1;
    int place = (int) ((x - getPaddingLeft()) / slot);
    place = Math.max(0, Math.min(mBars.size() - 1, place));
    return getLayoutDirection() == LAYOUT_DIRECTION_RTL ? mBars.size() - 1 - place : place;
  }

  private void choose(int index) {
    if (index < 0 || mListener == null) return;
    setChosen(index);
    mListener.onBarChosen(index);
  }

  @Override
  public boolean onTouchEvent(@NonNull MotionEvent event) {
    if (mListener == null || mBars.isEmpty()) return super.onTouchEvent(event);
    switch (event.getActionMasked()) {
      case MotionEvent.ACTION_DOWN:
        mDownX = event.getX();
        mMoving = false;
        return true;
      case MotionEvent.ACTION_MOVE:
        if (!mMoving && Math.abs(event.getX() - mDownX) > mTouchSlop) {
          mMoving = true;
          getParent().requestDisallowInterceptTouchEvent(true);
        }
        if (mMoving && barAt(event.getX()) != mChosen) choose(barAt(event.getX()));
        return true;
      case MotionEvent.ACTION_UP:
        if (!mMoving) {
          choose(barAt(event.getX()));
          performClick();
        }
        return true;
      default:
        return true;
    }
  }

  @Override
  public boolean performClick() {
    return super.performClick(); // the bar was chosen with its place in onTouchEvent
  }

  @Override
  protected boolean dispatchHoverEvent(@NonNull MotionEvent event) {
    return mHelper.dispatchHoverEvent(event) || super.dispatchHoverEvent(event);
  }

  @Override
  public boolean dispatchKeyEvent(@NonNull KeyEvent event) {
    return mHelper.dispatchKeyEvent(event) || super.dispatchKeyEvent(event);
  }

  @Override
  protected void onFocusChanged(boolean gained, int direction, @Nullable Rect previous) {
    super.onFocusChanged(gained, direction, previous);
    mHelper.onFocusChanged(gained, direction, previous);
  }

  /** The bars as elements for TalkBack and the keyboard. */
  private final class Bars extends ExploreByTouchHelper {
    private final Rect mBounds = new Rect();

    Bars() {
      super(StatsBarChartView.this);
    }

    @Override
    protected int getVirtualViewAt(float x, float y) {
      int bar = barAt(x);
      return bar < 0 ? INVALID_ID : bar;
    }

    @Override
    protected void getVisibleVirtualViews(@NonNull List<Integer> ids) {
      for (int i = 0; i < mBars.size(); i++) ids.add(i);
    }

    @Override
    protected void onPopulateNodeForVirtualView(int id, @NonNull AccessibilityNodeInfoCompat node) {
      if (id >= mBars.size()) { // the chart has changed since
        node.setContentDescription("");
        mBounds.set(0, 0, 1, 1);
      } else {
        node.setContentDescription(mBars.get(id).description);
        float left = left(id);
        mBounds.set((int) left, 0, Math.max((int) left + 1, (int) (left + slot())), Math.max(1, getHeight()));
        node.setSelected(id == mChosen);
        if (mListener != null) {
          node.setClickable(true);
          node.addAction(AccessibilityNodeInfoCompat.ACTION_CLICK);
        }
      }
      node.setBoundsInParent(mBounds);
    }

    @Override
    protected boolean onPerformActionForVirtualView(int id, int action, @Nullable Bundle arguments) {
      if (action != AccessibilityNodeInfoCompat.ACTION_CLICK || id >= mBars.size()) return false;
      choose(id);
      return true;
    }
  }
}
