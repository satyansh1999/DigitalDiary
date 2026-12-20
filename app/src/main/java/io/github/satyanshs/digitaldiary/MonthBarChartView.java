package io.github.satyanshs.digitaldiary;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.color.MaterialColors;

import java.util.Locale;

/**
 * Twelve vertical bars (entries per month) for the statistics screen, drawn with plain
 * {@link Canvas} calls (no chart library). Colours are theme attributes: bars
 * {@code colorPrimary}, the current month {@code colorTertiary}, empty months a short
 * {@code colorSurfaceVariant} stub, labels {@code colorOnSurfaceVariant}. Each bar has its count
 * above it and its month below (short name, or the first letter when bars are narrow). Screen
 * readers get the whole series from the content description set by the caller.
 */
public class MonthBarChartView extends View {
  private final Paint mBarPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint mLabelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final RectF mRect = new RectF();
  private final int mBarColor, mHighlightColor, mEmptyColor;
  private final float mDensity;
  private int[] mCounts = new int[12];
  private String[] mLabels = new String[12];
  private int mHighlight = -1;

  public MonthBarChartView(@NonNull Context context) {
    this(context, null);
  }

  public MonthBarChartView(@NonNull Context context, @Nullable AttributeSet attrs) {
    super(context, attrs);
    mDensity = getResources().getDisplayMetrics().density;
    mBarColor = MaterialColors.getColor(this, androidx.appcompat.R.attr.colorPrimary);
    mHighlightColor = MaterialColors.getColor(this, com.google.android.material.R.attr.colorTertiary);
    mEmptyColor = MaterialColors.getColor(this, com.google.android.material.R.attr.colorSurfaceVariant);
    mLabelPaint.setColor(MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurfaceVariant));
    mLabelPaint.setTextAlign(Paint.Align.CENTER);
    mLabelPaint.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 11,
        getResources().getDisplayMetrics()));
    Locale locale = Locale.getDefault();
    for (int i = 0; i < 12; i++) mLabels[i] = DateLabels.shortMonth(i, locale);
  }

  /**
   * @param counts    12 values, January first
   * @param highlight 0-based month to draw in the highlight colour, or -1
   */
  public void setData(@NonNull int[] counts, int highlight) {
    mCounts = counts.clone();
    mHighlight = highlight;
    invalidate();
  }

  @Override
  protected void onDraw(@NonNull Canvas canvas) {
    super.onDraw(canvas);
    int max = 0;
    for (int count : mCounts) max = Math.max(max, count);
    float left = getPaddingLeft();
    float width = getWidth() - getPaddingLeft() - getPaddingRight();
    float slot = width / 12f;
    float barWidth = Math.min(slot * 0.6f, 28 * mDensity);
    float textHeight = mLabelPaint.getFontSpacing();
    float bottom = getHeight() - getPaddingBottom() - textHeight - 4 * mDensity;
    float top = getPaddingTop() + textHeight + 2 * mDensity;
    float chartHeight = Math.max(1, bottom - top);
    float radius = Math.min(barWidth / 2, 6 * mDensity);

    // Short names if they all fit, otherwise first letters.
    boolean shortNames = true;
    for (String label : mLabels) {
      if (mLabelPaint.measureText(label) > slot - 2 * mDensity) shortNames = false;
    }
    boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;

    for (int i = 0; i < 12; i++) {
      int position = rtl ? 11 - i : i;
      float centre = left + slot * position + slot / 2;
      int count = mCounts[i];
      float height = max == 0 ? 0 : chartHeight * count / max;
      if (count > 0) {
        height = Math.max(height, 3 * mDensity);
        mBarPaint.setColor(i == mHighlight ? mHighlightColor : mBarColor);
      } else {
        height = 2 * mDensity;
        mBarPaint.setColor(mEmptyColor);
      }
      mRect.set(centre - barWidth / 2, bottom - height, centre + barWidth / 2, bottom);
      canvas.drawRoundRect(mRect, radius, radius, mBarPaint);
      if (count > 0) {
        canvas.drawText(String.valueOf(count), centre, bottom - height - 4 * mDensity, mLabelPaint);
      }
      String label = shortNames ? mLabels[i] : mLabels[i].substring(0, 1);
      canvas.drawText(label, centre, getHeight() - getPaddingBottom() - mLabelPaint.descent(), mLabelPaint);
    }
  }
}
