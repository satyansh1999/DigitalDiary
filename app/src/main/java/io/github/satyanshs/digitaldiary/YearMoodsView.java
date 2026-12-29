package io.github.satyanshs.digitaldiary;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Bundle;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat;
import androidx.customview.widget.ExploreByTouchHelper;

import com.google.android.material.color.MaterialColors;

import java.util.List;
import java.util.Locale;

/**
 * A year as one grid: a column for each month and a row for each day, with the mood of the day as
 * a digit on a shade of green (the same in all colour themes). Days with entries but no mood are
 * outlined, today has a ring. The cells are too small to be targets of their own: a tap opens the
 * month of its column. TalkBack and the keyboard have one element per month.
 */
public class YearMoodsView extends View {

  interface OnDayListener {
    /** @param day the row that was tapped, or 0 if the month was chosen without a day */
    void onDay(int month, int day);
  }

  private static final int[] SHADES = {R.color.mood_shade_1, R.color.mood_shade_2,
      R.color.mood_shade_3, R.color.mood_shade_4, R.color.mood_shade_5};
  private static final int MONTHS = 12, DAYS = 31;

  private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint mText = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final RectF mCell = new RectF();
  private final float mDensity;
  private final int mLabelColor, mOutlineColor, mRingColor;
  private final String[] mMonthNames = new String[MONTHS];
  private final Locale mLocale = Locale.getDefault();
  private final Months mHelper;

  private int mYear = 2000;
  private int mToday;
  private YearMoods mMoods = new YearMoods(mYear);
  @Nullable private OnDayListener mListener;
  // Measured
  private float mLabelWidth, mColumn, mRow, mLeft;

  public YearMoodsView(@NonNull Context context, @Nullable AttributeSet attrs) {
    super(context, attrs);
    mDensity = getResources().getDisplayMetrics().density;
    mLabelColor = MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurfaceVariant);
    mOutlineColor = MaterialColors.getColor(this, com.google.android.material.R.attr.colorOutline);
    mRingColor = MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurface);
    mText.setTextAlign(Paint.Align.CENTER);
    mText.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 12,
        getResources().getDisplayMetrics()));
    for (int month = 0; month < MONTHS; month++) {
      mMonthNames[month] = DateLabels.shortMonth(month, mLocale);
    }
    mHelper = new Months();
    ViewCompat.setAccessibilityDelegate(this, mHelper);
    setFocusable(true);
  }

  /** The shade of a mood (1 to 5). */
  static int shade(@NonNull Context context, int mood) {
    return ContextCompat.getColor(context, SHADES[mood - 1]);
  }

  /** The colour of the digit on {@link #shade}. */
  static int onShade(@NonNull Context context, int mood) {
    return ContextCompat.getColor(context, mood <= 3 ? R.color.on_mood_shade_light
        : R.color.on_mood_shade_dark);
  }

  /** @param today {@link Days#number} */
  void setYear(int year, @NonNull YearMoods moods, int today) {
    mYear = year;
    mMoods = moods;
    mToday = today;
    mHelper.invalidateRoot();
    invalidate();
  }

  void setOnDayListener(@Nullable OnDayListener listener) {
    mListener = listener;
  }

  @Override
  protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
    int width = getDefaultSize(getSuggestedMinimumWidth(), widthMeasureSpec);
    mLabelWidth = mText.measureText("31") + 8 * mDensity;
    float space = width - getPaddingLeft() - getPaddingRight() - mLabelWidth;
    mColumn = Math.max(1, Math.min(space / MONTHS, 48 * mDensity));
    mLeft = getPaddingLeft() + (space - mColumn * MONTHS) / 2; // in the middle of a wide screen
    mRow = Math.max(24 * mDensity, mText.getFontSpacing() + 6 * mDensity);
    float height = getPaddingTop() + getPaddingBottom() + mRow * (DAYS + 1);
    setMeasuredDimension(width, resolveSize((int) Math.ceil(height), heightMeasureSpec));
  }

  private boolean isRtl() {
    return getLayoutDirection() == LAYOUT_DIRECTION_RTL;
  }

  /** Left edge of a month; the numbers of the days are before January. */
  private float left(int month) {
    return isRtl() ? mLeft + (MONTHS - 1 - month) * mColumn : mLeft + mLabelWidth + month * mColumn;
  }

  /** Where the middle of a month's column is. */
  @VisibleForTesting
  float centreOf(int month) {
    return left(month) + mColumn / 2;
  }

  @Override
  protected void onDraw(@NonNull Canvas canvas) {
    super.onDraw(canvas);
    float toBaseline = (mRow - mText.descent() - mText.ascent()) / 2;
    float top = getPaddingTop();

    boolean fits = true;
    for (String name : mMonthNames) fits &= mText.measureText(name) <= mColumn - 2 * mDensity;
    mText.setColor(mLabelColor);
    for (int month = 0; month < MONTHS; month++) {
      String name = mMonthNames[month];
      canvas.drawText(fits ? name : name.substring(0, name.offsetByCodePoints(0, 1)),
          left(month) + mColumn / 2, top + toBaseline, mText);
    }
    float labels = isRtl() ? mLeft + MONTHS * mColumn + mLabelWidth / 2 : mLeft + mLabelWidth / 2;

    for (int day = 1; day <= DAYS; day++) {
      float y = top + day * mRow;
      mText.setColor(mLabelColor);
      canvas.drawText(String.format(mLocale, "%d", day), labels, y + toBaseline, mText);
      for (int month = 0; month < MONTHS; month++) {
        if (CalendarGrid.isValidDate(mYear, month, day)) {
          drawDay(canvas, month, day, left(month), y, toBaseline);
        }
      }
    }

    int focused = mHelper.getKeyboardFocusedVirtualViewId();
    if (focused >= 0) {
      mCell.set(left(focused), top, left(focused) + mColumn, top + (DAYS + 1) * mRow);
      drawOutline(canvas, mRingColor, 2 * mDensity, 4 * mDensity);
    }
  }

  private void drawDay(@NonNull Canvas canvas, int month, int day, float x, float y, float toBaseline) {
    float gap = 1.5f * mDensity, radius = 4 * mDensity;
    int mood = mMoods.mood(month, day);
    mCell.set(x + gap, y + gap, x + mColumn - gap, y + mRow - gap);
    if (mood != YearMoods.NONE) {
      mPaint.setStyle(Paint.Style.FILL);
      mPaint.setColor(shade(getContext(), mood));
      canvas.drawRoundRect(mCell, radius, radius, mPaint);
      mText.setColor(onShade(getContext(), mood));
      canvas.drawText(String.format(mLocale, "%d", mood), x + mColumn / 2, y + toBaseline, mText);
    } else if (mMoods.entries(month, day) > 0) {
      drawOutline(canvas, mOutlineColor, 1 * mDensity, radius);
    }
    if (Days.number(mYear, month, day) == mToday) {
      mCell.set(x, y, x + mColumn, y + mRow);
      drawOutline(canvas, mRingColor, 2 * mDensity, radius + gap);
    }
  }

  private void drawOutline(@NonNull Canvas canvas, int color, float width, float radius) {
    mPaint.setStyle(Paint.Style.STROKE);
    mPaint.setStrokeWidth(width);
    mPaint.setColor(color);
    mCell.inset(width / 2, width / 2);
    canvas.drawRoundRect(mCell, radius, radius, mPaint);
  }

  // --- Touch, keyboard and TalkBack ----------------------------------------------------------------

  /** The month of the column at {@code x}, or -1. */
  private int monthAt(float x) {
    for (int month = 0; month < MONTHS; month++) {
      if (x >= left(month) && x < left(month) + mColumn) return month;
    }
    return -1;
  }

  /** The day of the row at {@code y}; 0 for the names of the months and for days a month hasn't. */
  private int dayAt(int month, float y) {
    int day = (int) ((y - getPaddingTop()) / mRow);
    return CalendarGrid.isValidDate(mYear, month, day) ? day : 0;
  }

  @Override
  public boolean onTouchEvent(@NonNull MotionEvent event) {
    if (event.getActionMasked() == MotionEvent.ACTION_UP) {
      int month = monthAt(event.getX());
      if (month >= 0) {
        performClick();
        if (mListener != null) mListener.onDay(month, dayAt(month, event.getY()));
      }
    }
    return true;
  }

  @Override
  public boolean performClick() {
    return super.performClick(); // the month depends on the place, see onTouchEvent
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

  /** "March, 12 days written, mostly Good". */
  @NonNull
  private String describe(int month) {
    String name = DateLabels.monthName(month, mLocale);
    int days = mMoods.daysWritten(month);
    if (days == 0) return getResources().getString(R.string.calendar_year_month_none, name);
    String text = getResources().getQuantityString(R.plurals.calendar_year_month, days, name, days);
    int mood = mMoods.usualMood(month);
    return mood == YearMoods.NONE ? text : getResources().getString(R.string.calendar_year_mostly,
        text, getResources().getString(MoodPicker.labelFor(mood)));
  }

  private final class Months extends ExploreByTouchHelper {
    private final Rect mBounds = new Rect();

    Months() {
      super(YearMoodsView.this);
    }

    @Override
    protected int getVirtualViewAt(float x, float y) {
      int month = monthAt(x);
      return month < 0 ? INVALID_ID : month;
    }

    @Override
    protected void getVisibleVirtualViews(@NonNull List<Integer> ids) {
      for (int month = 0; month < MONTHS; month++) ids.add(month);
    }

    @Override
    protected void onVirtualViewKeyboardFocusChanged(int month, boolean hasFocus) {
      invalidate();
    }

    @Override
    protected void onPopulateNodeForVirtualView(int month, @NonNull AccessibilityNodeInfoCompat node) {
      node.setContentDescription(describe(month));
      node.setClickable(true);
      node.addAction(AccessibilityNodeInfoCompat.ACTION_CLICK);
      mBounds.set((int) left(month), 0, Math.max((int) left(month) + 1, (int) (left(month) + mColumn)),
          Math.max(1, getHeight()));
      node.setBoundsInParent(mBounds);
    }

    @Override
    protected boolean onPerformActionForVirtualView(int month, int action, @Nullable Bundle arguments) {
      if (action != AccessibilityNodeInfoCompat.ACTION_CLICK || mListener == null) return false;
      mListener.onDay(month, 0);
      return true;
    }
  }
}
