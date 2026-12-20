package io.github.satyanshs.digitaldiary;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.color.MaterialColors;

/**
 * Small preview of a colour theme in {@link ColourThemeSheet}: a rounded card in the theme's
 * surface colour with an outline, two "text" bars in its on-surface colours and three dots in
 * its primary, secondary and tertiary colours. Decorative only (not important for
 * accessibility); the row's text names the theme.
 */
public class ThemeSwatchView extends View {
  private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final RectF mRect = new RectF();
  private final float mDp;
  @ColorInt
  private int mSurface, mOutline, mOnSurface, mOnSurfaceVariant, mPrimary, mSecondary, mTertiary;

  public ThemeSwatchView(@NonNull Context context, @Nullable AttributeSet attrs) {
    super(context, attrs);
    mDp = getResources().getDisplayMetrics().density;
    setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
  }

  /** Reads the preview colours from {@code themed}, a context themed with the colour theme. */
  public void setColours(@NonNull Context themed) {
    mSurface = MaterialColors.getColor(themed, com.google.android.material.R.attr.colorSurface, 0);
    mOutline = MaterialColors.getColor(themed, com.google.android.material.R.attr.colorOutlineVariant, 0);
    mOnSurface = MaterialColors.getColor(themed, com.google.android.material.R.attr.colorOnSurface, 0);
    mOnSurfaceVariant = MaterialColors.getColor(themed, com.google.android.material.R.attr.colorOnSurfaceVariant, 0);
    mPrimary = MaterialColors.getColor(themed, androidx.appcompat.R.attr.colorPrimary, 0);
    mSecondary = MaterialColors.getColor(themed, com.google.android.material.R.attr.colorSecondary, 0);
    mTertiary = MaterialColors.getColor(themed, com.google.android.material.R.attr.colorTertiary, 0);
    invalidate();
  }

  @Override
  protected void onDraw(@NonNull Canvas canvas) {
    super.onDraw(canvas);
    float w = getWidth(), h = getHeight(), stroke = mDp;
    float radius = 10 * mDp;

    mRect.set(stroke / 2, stroke / 2, w - stroke / 2, h - stroke / 2);
    mPaint.setStyle(Paint.Style.FILL);
    mPaint.setColor(mSurface);
    canvas.drawRoundRect(mRect, radius, radius, mPaint);
    mPaint.setStyle(Paint.Style.STROKE);
    mPaint.setStrokeWidth(stroke);
    mPaint.setColor(mOutline);
    canvas.drawRoundRect(mRect, radius, radius, mPaint);

    // Two "lines of text" at the top.
    mPaint.setStyle(Paint.Style.FILL);
    float pad = 8 * mDp, bar = 4 * mDp;
    mPaint.setColor(mOnSurface);
    mRect.set(pad, pad, w * 0.75f, pad + bar);
    canvas.drawRoundRect(mRect, bar / 2, bar / 2, mPaint);
    mPaint.setColor(mOnSurfaceVariant);
    mRect.set(pad, pad + 2 * bar, w * 0.55f, pad + 3 * bar);
    canvas.drawRoundRect(mRect, bar / 2, bar / 2, mPaint);

    // Three accent dots along the bottom.
    float r = 6 * mDp, cy = h - pad - r, gap = 4 * mDp;
    int[] dots = {mPrimary, mSecondary, mTertiary};
    for (int i = 0; i < dots.length; i++) {
      mPaint.setColor(dots[i]);
      canvas.drawCircle(pad + r + i * (2 * r + gap), cy, r, mPaint);
    }
  }
}
