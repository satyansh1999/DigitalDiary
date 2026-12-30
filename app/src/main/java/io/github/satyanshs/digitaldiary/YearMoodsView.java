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
import androidx.core.view.ViewCompat;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat;
import androidx.customview.widget.ExploreByTouchHelper;

import com.google.android.material.color.MaterialColors;

import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/**
 * A year as twelve small months, three across (more on a wide screen). A day is a dot in the
 * colour of its mood ({@link MoodColours}), an outline if it has entries but no mood, and a faint
 * dot without entries; today has a ring. The days are too small to be targets of their own: a tap
 * opens the month, with the nearest day highlighted. TalkBack and the keyboard have one element
 * per month.
 */
public class YearMoodsView extends View {

  interface OnDayListener {
    /** @param day the day that was tapped, or 0 if the month was chosen without a day */
    void onDay(int month, int day);
  }

  private static final int MONTHS = 12;
  /** Every month has room for six weeks, so that the months of a line end at the same height. */
  private static final int WEEKS = 6;

  private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint mText = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final RectF mBox = new RectF();
  private final float mDensity;
  private final int mLabelColor, mOutlineColor, mFaintColor, mRingColor;
  private final int mFirstDayOfWeek = Calendar.getInstance().getFirstDayOfWeek();
  private final String[] mMonthNames = new String[MONTHS];
  private final Months mHelper;
  @Nullable private OnDayListener mListener;

  private int mYear;
  private YearMoods mMoods = new YearMoods(0);
  private int mToday;

  /** Months in a line. */
  private int mColumns = 3;
  /** Width of a month with half of the space on both sides, height with the space below. */
  private float mMonthWidth, mMonthHeight;
  /** Height of the name of a month, size of the square of a day. */
  private float mTitle, mCell;

  public YearMoodsView(@NonNull Context context, @Nullable AttributeSet attrs) {
    super(context, attrs);
    mDensity = getResources().getDisplayMetrics().density;
    mLabelColor = MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurface);
    mOutlineColor = MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurfaceVariant);
    mFaintColor = MaterialColors.getColor(this, com.google.android.material.R.attr.colorOutlineVariant);
    mRingColor = mLabelColor;
    mText.setColor(mLabelColor);
    mText.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 14,
        getResources().getDisplayMetrics()));
    for (int month = 0; month < MONTHS; month++) {
      mMonthNames[month] = DateLabels.shortMonth(month, Locale.getDefault());
    }
    mHelper = new Months();
    ViewCompat.setAccessibilityDelegate(this, mHelper);
    setFocusable(true);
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
    float space = Math.max(1, width - getPaddingLeft() - getPaddingRight());
    mColumns = space >= 800 * mDensity ? 6 : space >= 540 * mDensity ? 4 : 3;
    mMonthWidth = space / mColumns;
    mCell = Math.max(1, Math.min((mMonthWidth - 12 * mDensity) / CalendarGrid.COLUMNS, 24 * mDensity));
    mTitle = mText.getFontSpacing() + 2 * mDensity;
    mMonthHeight = mTitle + WEEKS * mCell + 8 * mDensity;
    float height = getPaddingTop() + getPaddingBottom() + mMonthHeight * (MONTHS / mColumns);
    setMeasuredDimension(width, resolveSize((int) Math.ceil(height), heightMeasureSpec));
  }

  private boolean isRtl() {
    return getLayoutDirection() == LAYOUT_DIRECTION_RTL;
  }

  /** Left edge of the days of a month, which are in the middle of its place. */
  private float left(int month) {
    int column = month % mColumns;
    if (isRtl()) column = mColumns - 1 - column;
    return getPaddingLeft() + column * mMonthWidth + (mMonthWidth - CalendarGrid.COLUMNS * mCell) / 2;
  }

  private float top(int month) {
    return getPaddingTop() + month / mColumns * mMonthHeight;
  }

  /** The middle of a day, as x and y. */
  @NonNull
  @VisibleForTesting
  float[] centreOf(int month, int day) {
    int cell = CalendarGrid.of(mYear, month, mFirstDayOfWeek).cellOf(day);
    int column = cell % CalendarGrid.COLUMNS;
    if (isRtl()) column = CalendarGrid.COLUMNS - 1 - column;
    return new float[]{left(month) + (column + 0.5f) * mCell,
        top(month) + mTitle + (cell / CalendarGrid.COLUMNS + 0.5f) * mCell};
  }

  @Override
  protected void onDraw(@NonNull Canvas canvas) {
    super.onDraw(canvas);
    boolean rtl = isRtl();
    mText.setTextAlign(rtl ? Paint.Align.RIGHT : Paint.Align.LEFT);
    for (int month = 0; month < MONTHS; month++) {
      // In line with the first dot, which is smaller than its square.
      float inset = 0.1f * mCell;
      canvas.drawText(mMonthNames[month],
          rtl ? left(month) + CalendarGrid.COLUMNS * mCell - inset : left(month) + inset,
          top(month) - mText.ascent(), mText);
      for (int day = 1; day <= CalendarGrid.daysInMonth(mYear, month); day++) {
        drawDay(canvas, month, day);
      }
    }
    int focused = mHelper.getKeyboardFocusedVirtualViewId();
    if (focused >= 0) {
      mPaint.setStyle(Paint.Style.STROKE);
      mPaint.setStrokeWidth(2 * mDensity);
      mPaint.setColor(mRingColor);
      mBox.set(left(focused) - 4 * mDensity, top(focused),
          left(focused) + CalendarGrid.COLUMNS * mCell + 4 * mDensity,
          top(focused) + mMonthHeight - 4 * mDensity);
      canvas.drawRoundRect(mBox, 4 * mDensity, 4 * mDensity, mPaint);
    }
  }

  private void drawDay(@NonNull Canvas canvas, int month, int day) {
    float[] centre = centreOf(month, day);
    int mood = mMoods.mood(month, day);
    if (mood != YearMoods.NONE) {
      drawDot(canvas, centre, 0.4f * mCell, MoodColours.of(getContext(), mood));
    } else if (mMoods.entries(month, day) > 0) {
      drawRing(canvas, centre, 0.4f * mCell, 1.25f * mDensity, mOutlineColor);
    } else {
      drawDot(canvas, centre, 0.13f * mCell, mFaintColor);
    }
    if (Days.number(mYear, month, day) == mToday) {
      drawRing(canvas, centre, 0.56f * mCell, 1.5f * mDensity, mRingColor);
    }
  }

  private void drawDot(@NonNull Canvas canvas, @NonNull float[] centre, float radius, int color) {
    mPaint.setStyle(Paint.Style.FILL);
    mPaint.setColor(color);
    canvas.drawCircle(centre[0], centre[1], radius, mPaint);
  }

  /** @param radius to the outer edge */
  private void drawRing(@NonNull Canvas canvas, @NonNull float[] centre, float radius, float width,
                        int color) {
    mPaint.setStyle(Paint.Style.STROKE);
    mPaint.setStrokeWidth(width);
    mPaint.setColor(color);
    canvas.drawCircle(centre[0], centre[1], radius - width / 2, mPaint);
  }

  // --- Touch, keyboard and TalkBack ----------------------------------------------------------------

  /** The month at this place, or -1. */
  private int monthAt(float x, float y) {
    int column = (int) Math.floor((x - getPaddingLeft()) / mMonthWidth);
    int line = (int) Math.floor((y - getPaddingTop()) / mMonthHeight);
    if (column < 0 || column >= mColumns || line < 0 || line >= MONTHS / mColumns) return -1;
    return line * mColumns + (isRtl() ? mColumns - 1 - column : column);
  }

  /** The day at this place of a month; 0 for its name and for the places without a day. */
  private int dayAt(int month, float x, float y) {
    int column = (int) Math.floor((x - left(month)) / mCell);
    int week = (int) Math.floor((y - top(month) - mTitle) / mCell);
    if (column < 0 || column >= CalendarGrid.COLUMNS || week < 0) return 0;
    if (isRtl()) column = CalendarGrid.COLUMNS - 1 - column;
    return CalendarGrid.of(mYear, month, mFirstDayOfWeek)
        .dayAt(week * CalendarGrid.COLUMNS + column);
  }

  @Override
  public boolean onTouchEvent(@NonNull MotionEvent event) {
    if (event.getActionMasked() == MotionEvent.ACTION_UP) {
      int month = monthAt(event.getX(), event.getY());
      if (month >= 0) {
        performClick();
        if (mListener != null) mListener.onDay(month, dayAt(month, event.getX(), event.getY()));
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
    String name = DateLabels.monthName(month, Locale.getDefault());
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
      int month = monthAt(x, y);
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
      int x = (int) left(month), y = (int) top(month);
      mBounds.set(x, y, Math.max(x + 1, (int) (left(month) + CalendarGrid.COLUMNS * mCell)),
          Math.max(y + 1, (int) (top(month) + mMonthHeight)));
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
