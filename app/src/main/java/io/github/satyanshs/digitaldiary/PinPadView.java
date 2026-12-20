package io.github.satyanshs.digitaldiary;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Bundle;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.SoundEffectConstants;
import android.view.View;
import android.widget.Button;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;
import androidx.core.view.ViewCompat;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat;
import androidx.customview.widget.ExploreByTouchHelper;

import com.google.android.material.color.MaterialColors;

import java.util.List;

/**
 * The PIN keypad: digits 1-6 plus a "check" (enter) key, in one of three modes.
 *
 * <ul>
 *   <li>{@link #MODE_STEALTH}: draws nothing. Used by {@link LockScreenActivity} on an all-black
 *       screen. The keys are invisible zones (see {@link #STEALTH_ZONES}): a 2&times;3 grid in the
 *       corners and side-middles (1 top-left, 2 top-right, 3 middle-left, 4 middle-right,
 *       5 bottom-left, 6 bottom-right) and a full-height strip down the middle that is the check
 *       key. This is the same geometry as the original lock screen layout, so existing users'
 *       muscle memory still works.</li>
 *   <li>{@link #MODE_PRACTICE}: the same zones with faint outlines and labels, on black, so new
 *       users can learn the hidden layout (setup "Practice" step, and the welcome diagram with
 *       {@link #setInteractive(boolean) interaction off}).</li>
 *   <li>{@link #MODE_VISIBLE}: a normal compact keypad for setting or confirming a PIN inside the
 *       app: three rows of round keys 1 2 / 3 4 / 5 6 (left and right columns, as on the lock
 *       screen) with a tall check key between them, a row of dots showing how many digits were
 *       typed, and a backspace key.</li>
 * </ul>
 *
 * <p>The view does not store digits; the owner keeps a {@link PinBuffer} and is told about each
 * key through {@link Listener}. Holding the check key for {@link #HOLD_TO_RECOVER_MS} calls
 * {@link Listener#onCheckHeld()} instead of {@link Listener#onCheck()} (the hidden "forgot PIN"
 * gesture on the lock screen). Keys are exposed to TalkBack as virtual buttons in every mode
 * (long-press the check key for the hold action).
 */
public class PinPadView extends View {

  /** Invisible zones (lock screen). */
  public static final int MODE_STEALTH = 0;
  /** Outlined zones on black (teaching the lock screen layout). */
  public static final int MODE_PRACTICE = 1;
  /** Visible round keys with dots and backspace. */
  public static final int MODE_VISIBLE = 2;

  /** How long the check key must be held to trigger {@link Listener#onCheckHeld()}. */
  public static final long HOLD_TO_RECOVER_MS = 2000;

  /** Receives key presses on the main thread. */
  public interface Listener {
    /** A digit key '1'-'6' was tapped. */
    void onDigit(char digit);

    /** The backspace key was tapped ({@link #MODE_VISIBLE} only). */
    default void onBackspace() {}

    /** The check key was tapped. */
    void onCheck();

    /** The check key was held for {@link #HOLD_TO_RECOVER_MS}. */
    default void onCheckHeld() {}
  }

  private static final int KEY_NONE = -1;
  /** Keys 0-5 are the digits '1'-'6'. */
  private static final int DIGIT_KEYS = 6;
  private static final int KEY_CHECK = 6;
  private static final int KEY_BACKSPACE = 7;
  private static final int KEY_COUNT = 8;

  /**
   * Lock-screen zones as fractions {left, top, right, bottom} of the view, for digits 1-6 and
   * then the check strip. Zones are 30% wide; rows are 30% tall at the top, middle (35-65%) and
   * bottom; the check strip is the middle 20% of the width, full height. Taps in the gaps do
   * nothing.
   */
  static final float[][] STEALTH_ZONES = {
      {0f, 0f, .3f, .3f},      // 1 top-left
      {.7f, 0f, 1f, .3f},      // 2 top-right
      {0f, .35f, .3f, .65f},   // 3 middle-left
      {.7f, .35f, 1f, .65f},   // 4 middle-right
      {0f, .7f, .3f, 1f},      // 5 bottom-left
      {.7f, .7f, 1f, 1f},      // 6 bottom-right
      {.4f, 0f, .6f, 1f},      // check strip
  };

  private int mMode = MODE_STEALTH;
  private boolean mInteractive = true;
  @Nullable private Listener mListener;
  private int mFilledCount;

  private final RectF[] mKeyRects = new RectF[KEY_COUNT];
  private int mPressedKey = KEY_NONE;
  private boolean mHoldFired;
  private final Runnable mHoldRunnable = this::onHoldTimeout;

  private final Paint mFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint mStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint mTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Path mPath = new Path();
  private final float mDp;
  /** Largest visible-mode key ({@code R.dimen.pin_pad_key_size}: 72dp, 56dp in landscape). */
  private final float mMaxKeySize;

  private final PadAccessibilityHelper mA11yHelper;

  public PinPadView(@NonNull Context context) {
    this(context, null);
  }

  public PinPadView(@NonNull Context context, @Nullable AttributeSet attrs) {
    super(context, attrs);
    mDp = getResources().getDisplayMetrics().density;
    mMaxKeySize = getResources().getDimension(R.dimen.pin_pad_key_size);
    for (int i = 0; i < KEY_COUNT; i++) mKeyRects[i] = new RectF();
    mStrokePaint.setStyle(Paint.Style.STROKE);
    mStrokePaint.setStrokeCap(Paint.Cap.ROUND);
    mStrokePaint.setStrokeJoin(Paint.Join.ROUND);
    mTextPaint.setTextAlign(Paint.Align.CENTER);
    setClickable(true);
    setFocusable(true);
    mA11yHelper = new PadAccessibilityHelper();
    ViewCompat.setAccessibilityDelegate(this, mA11yHelper);
  }

  /** @param mode {@link #MODE_STEALTH}, {@link #MODE_PRACTICE} or {@link #MODE_VISIBLE} */
  public void setMode(int mode) {
    mMode = mode;
    requestLayout();
    computeKeyRects(getWidth(), getHeight());
    invalidate();
    mA11yHelper.invalidateRoot();
  }

  public int getMode() {
    return mMode;
  }

  /** @param interactive false turns the pad into a static diagram (no touch, no a11y keys). */
  public void setInteractive(boolean interactive) {
    mInteractive = interactive;
    setClickable(interactive);
    setFocusable(interactive);
    setImportantForAccessibility(interactive
        ? IMPORTANT_FOR_ACCESSIBILITY_AUTO : IMPORTANT_FOR_ACCESSIBILITY_NO);
  }

  public void setListener(@Nullable Listener listener) {
    mListener = listener;
  }

  /** Number of dots to show ({@link #MODE_VISIBLE}). */
  public void setFilledCount(int count) {
    if (count != mFilledCount) {
      mFilledCount = count;
      invalidate();
      mA11yHelper.invalidateVirtualView(KEY_BACKSPACE);
    }
  }

  @Override
  public void setEnabled(boolean enabled) {
    super.setEnabled(enabled);
    if (!enabled) cancelPress();
    if (mMode == MODE_VISIBLE) setAlpha(enabled ? 1f : 0.38f);
  }

  /** Short horizontal shake, e.g. after a wrong PIN ({@link #MODE_VISIBLE}). */
  public void shake() {
    animate().cancel();
    setTranslationX(0);
    float d = 12 * mDp;
    animate().translationX(d).setDuration(50).withEndAction(() ->
        animate().translationX(-d).setDuration(80).withEndAction(() ->
            animate().translationX(d / 2).setDuration(60).withEndAction(() ->
                animate().translationX(0).setDuration(40)))).start();
  }

  // --- Layout ----------------------------------------------------------------------------------

  private float visibleKeySize(int w, int h) {
    float dotsHeight = 48 * mDp;
    float bySize = mMaxKeySize;
    float byHeight = (h - dotsHeight - 2 * 12 * mDp) / 3f;
    float byWidth = (w - 2 * 24 * mDp) / 3f;
    return Math.max(24 * mDp, Math.min(bySize, Math.min(byHeight, byWidth)));
  }

  @Override
  protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
    if (mMode == MODE_VISIBLE) {
      int desiredW = (int) (3 * mMaxKeySize + 2 * 24 * mDp + 32 * mDp);
      int desiredH = (int) (48 * mDp + 3 * mMaxKeySize + 2 * 12 * mDp + 16 * mDp);
      setMeasuredDimension(resolveSize(desiredW, widthMeasureSpec),
          resolveSize(desiredH, heightMeasureSpec));
    } else {
      super.onMeasure(widthMeasureSpec, heightMeasureSpec);
    }
  }

  @Override
  protected void onSizeChanged(int w, int h, int oldw, int oldh) {
    super.onSizeChanged(w, h, oldw, oldh);
    computeKeyRects(w, h);
  }

  private void computeKeyRects(int w, int h) {
    if (mMode != MODE_VISIBLE) {
      for (int i = 0; i <= KEY_CHECK; i++) {
        float[] z = STEALTH_ZONES[i];
        mKeyRects[i].set(z[0] * w, z[1] * h, z[2] * w, z[3] * h);
      }
      mKeyRects[KEY_BACKSPACE].setEmpty();
      return;
    }
    float dotsHeight = 48 * mDp;
    float key = visibleKeySize(w, h);
    float colGap = 24 * mDp;
    float rowGap = 12 * mDp;
    float gridW = 3 * key + 2 * colGap;
    float gridH = 3 * key + 2 * rowGap;
    float left = (w - gridW) / 2f;
    float top = dotsHeight + Math.max(0, (h - dotsHeight - gridH) / 2f);
    for (int row = 0; row < 3; row++) {
      float y = top + row * (key + rowGap);
      mKeyRects[row * 2].set(left, y, left + key, y + key);                       // 1, 3, 5
      float rx = left + 2 * (key + colGap);
      mKeyRects[row * 2 + 1].set(rx, y, rx + key, y + key);                       // 2, 4, 6
    }
    float cx = left + key + colGap;
    mKeyRects[KEY_CHECK].set(cx, top, cx + key, top + gridH);
    float bs = 48 * mDp;
    float bcx = left + 2 * (key + colGap) + key / 2f;
    float bcy = dotsHeight / 2f;
    mKeyRects[KEY_BACKSPACE].set(bcx - bs / 2, bcy - bs / 2, bcx + bs / 2, bcy + bs / 2);
  }

  // --- Drawing ---------------------------------------------------------------------------------

  @Override
  protected void onDraw(@NonNull Canvas canvas) {
    super.onDraw(canvas);
    if (mMode == MODE_PRACTICE) {
      drawPractice(canvas);
    } else if (mMode == MODE_VISIBLE) {
      drawVisible(canvas);
    }
    // MODE_STEALTH: nothing at all.
  }

  /** Faint outlines on black: this replicates the lock screen, so it uses white on black. */
  private void drawPractice(Canvas canvas) {
    float inset = 3 * mDp;
    float radius = 12 * mDp;
    mStrokePaint.setStrokeWidth(1.5f * mDp);
    mStrokePaint.setColor(Color.argb(110, 255, 255, 255));
    mTextPaint.setColor(Color.argb(150, 255, 255, 255));
    mTextPaint.setTextSize(Math.max(12 * mDp, Math.min(mKeyRects[0].height(), mKeyRects[0].width()) * 0.25f));
    RectF r = new RectF();
    for (int i = 0; i <= KEY_CHECK; i++) {
      r.set(mKeyRects[i]);
      r.inset(inset, inset);
      if (i == mPressedKey) {
        mFillPaint.setColor(Color.argb(60, 255, 255, 255));
        canvas.drawRoundRect(r, radius, radius, mFillPaint);
      }
      canvas.drawRoundRect(r, radius, radius, mStrokePaint);
      if (i < DIGIT_KEYS) {
        drawCenteredText(canvas, String.valueOf((char) ('1' + i)), r.centerX(), r.centerY());
      } else {
        mStrokePaint.setColor(Color.argb(150, 255, 255, 255));
        drawCheckGlyph(canvas, r.centerX(), r.centerY(), Math.min(r.width() * 0.5f, 20 * mDp));
        mStrokePaint.setColor(Color.argb(110, 255, 255, 255));
      }
    }
  }

  private void drawVisible(Canvas canvas) {
    int keyColor = MaterialColors.getColor(this,
        com.google.android.material.R.attr.colorSurfaceContainerHighest, Color.LTGRAY);
    int onSurface = MaterialColors.getColor(this,
        com.google.android.material.R.attr.colorOnSurface, Color.BLACK);
    int onSurfaceVariant = MaterialColors.getColor(this,
        com.google.android.material.R.attr.colorOnSurfaceVariant, Color.DKGRAY);
    int primary = MaterialColors.getColor(this, androidx.appcompat.R.attr.colorPrimary, Color.DKGRAY);
    int onPrimary = MaterialColors.getColor(this,
        com.google.android.material.R.attr.colorOnPrimary, Color.WHITE);
    if (ColorUtils.calculateContrast(onPrimary, ColorUtils.setAlphaComponent(primary, 255)) < 3) {
      // The theme's on-primary colour is unreadable on its primary (the app theme sets both to
      // the same colour): fall back to black or white so the check mark stays visible.
      onPrimary = MaterialColors.isColorLight(primary) ? Color.BLACK : Color.WHITE;
    }
    int pressedOverlay = MaterialColors.compositeARGBWithAlpha(onSurface, 31); // ~12%

    // Digit keys.
    mTextPaint.setColor(onSurface);
    float textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 28,
        getResources().getDisplayMetrics());
    mTextPaint.setTextSize(Math.min(textSize, mKeyRects[0].height() * 0.45f));
    for (int i = 0; i < DIGIT_KEYS; i++) {
      RectF r = mKeyRects[i];
      float radius = r.width() / 2f;
      mFillPaint.setColor(keyColor);
      canvas.drawCircle(r.centerX(), r.centerY(), radius, mFillPaint);
      if (i == mPressedKey) {
        mFillPaint.setColor(pressedOverlay);
        canvas.drawCircle(r.centerX(), r.centerY(), radius, mFillPaint);
      }
      drawCenteredText(canvas, String.valueOf((char) ('1' + i)), r.centerX(), r.centerY());
    }

    // Check key: a tall pill between the columns, like the lock screen's middle strip.
    RectF c = mKeyRects[KEY_CHECK];
    float pillRadius = c.width() / 2f;
    mFillPaint.setColor(primary);
    canvas.drawRoundRect(c, pillRadius, pillRadius, mFillPaint);
    if (mPressedKey == KEY_CHECK) {
      mFillPaint.setColor(MaterialColors.compositeARGBWithAlpha(onPrimary, 41));
      canvas.drawRoundRect(c, pillRadius, pillRadius, mFillPaint);
    }
    mStrokePaint.setColor(onPrimary);
    mStrokePaint.setStrokeWidth(3 * mDp);
    drawCheckGlyph(canvas, c.centerX(), c.centerY(), Math.min(c.width() * 0.4f, 28 * mDp));

    // Dots.
    float dotR = 5 * mDp;
    float spacing = 18 * mDp;
    int dots = Math.min(mFilledCount, PinRules.MAX_LENGTH);
    float startX = getWidth() / 2f - (dots - 1) * spacing / 2f;
    float dotY = 24 * mDp;
    mFillPaint.setColor(primary);
    for (int i = 0; i < dots; i++) {
      canvas.drawCircle(startX + i * spacing, dotY, dotR, mFillPaint);
    }

    // Backspace (dimmed when there is nothing to delete).
    RectF b = mKeyRects[KEY_BACKSPACE];
    if (mPressedKey == KEY_BACKSPACE) {
      mFillPaint.setColor(pressedOverlay);
      canvas.drawCircle(b.centerX(), b.centerY(), b.width() / 2f, mFillPaint);
    }
    mStrokePaint.setColor(mFilledCount > 0
        ? onSurfaceVariant : MaterialColors.compositeARGBWithAlpha(onSurfaceVariant, 97));
    mStrokePaint.setStrokeWidth(2 * mDp);
    drawBackspaceGlyph(canvas, b.centerX(), b.centerY());
  }

  private final Rect mTextBounds = new Rect();

  private void drawCenteredText(Canvas canvas, String text, float cx, float cy) {
    mTextPaint.getTextBounds(text, 0, text.length(), mTextBounds);
    canvas.drawText(text, cx, cy + mTextBounds.height() / 2f, mTextPaint);
  }

  private void drawCheckGlyph(Canvas canvas, float cx, float cy, float size) {
    mPath.reset();
    mPath.moveTo(cx - size * 0.45f, cy);
    mPath.lineTo(cx - size * 0.12f, cy + size * 0.32f);
    mPath.lineTo(cx + size * 0.45f, cy - size * 0.3f);
    canvas.drawPath(mPath, mStrokePaint);
  }

  private void drawBackspaceGlyph(Canvas canvas, float cx, float cy) {
    float u = mDp;
    mPath.reset();
    mPath.moveTo(cx - 12 * u, cy);
    mPath.lineTo(cx - 5 * u, cy - 8 * u);
    mPath.lineTo(cx + 11 * u, cy - 8 * u);
    mPath.lineTo(cx + 11 * u, cy + 8 * u);
    mPath.lineTo(cx - 5 * u, cy + 8 * u);
    mPath.close();
    mPath.moveTo(cx - 1 * u, cy - 4 * u);
    mPath.lineTo(cx + 7 * u, cy + 4 * u);
    mPath.moveTo(cx - 1 * u, cy + 4 * u);
    mPath.lineTo(cx + 7 * u, cy - 4 * u);
    canvas.drawPath(mPath, mStrokePaint);
  }

  // --- Touch -----------------------------------------------------------------------------------

  private int keyAt(float x, float y) {
    int last = mMode == MODE_VISIBLE ? KEY_BACKSPACE : KEY_CHECK;
    for (int i = 0; i <= last; i++) {
      if (mKeyRects[i].contains(x, y)) return i;
    }
    return KEY_NONE;
  }

  @Override
  public boolean onTouchEvent(MotionEvent event) {
    if (!mInteractive || !isEnabled()) return false;
    switch (event.getActionMasked()) {
      case MotionEvent.ACTION_DOWN:
        mPressedKey = keyAt(event.getX(), event.getY());
        mHoldFired = false;
        if (mPressedKey == KEY_CHECK) {
          postDelayed(mHoldRunnable, HOLD_TO_RECOVER_MS);
        }
        if (mMode != MODE_STEALTH) invalidate();
        return true;
      case MotionEvent.ACTION_MOVE:
        if (mPressedKey != KEY_NONE && keyAt(event.getX(), event.getY()) != mPressedKey) {
          cancelPress(); // slid off the key: neither a tap nor a hold
        }
        return true;
      case MotionEvent.ACTION_UP:
        removeCallbacks(mHoldRunnable);
        int key = mPressedKey;
        boolean held = mHoldFired;
        mPressedKey = KEY_NONE;
        if (mMode != MODE_STEALTH) invalidate();
        if (key != KEY_NONE && !held) {
          performClick();
          dispatchKey(key);
        }
        return true;
      case MotionEvent.ACTION_CANCEL:
        cancelPress();
        return true;
      default:
        return true;
    }
  }

  /** Keys are dispatched from {@link #onTouchEvent}; this only exists for accessibility services. */
  @Override
  public boolean performClick() {
    return super.performClick();
  }

  private void cancelPress() {
    removeCallbacks(mHoldRunnable);
    if (mPressedKey != KEY_NONE) {
      mPressedKey = KEY_NONE;
      if (mMode != MODE_STEALTH) invalidate();
    }
  }

  private void onHoldTimeout() {
    if (mPressedKey == KEY_CHECK) {
      mHoldFired = true;
      if (mListener != null) mListener.onCheckHeld();
    }
  }

  @Override
  protected void onDetachedFromWindow() {
    cancelPress();
    super.onDetachedFromWindow();
  }

  /** Hardware keyboard / emulator input: 1-6, Enter, Del. */
  @Override
  public boolean onKeyDown(int keyCode, KeyEvent event) {
    if (mInteractive && isEnabled()) {
      if (keyCode >= KeyEvent.KEYCODE_1 && keyCode <= KeyEvent.KEYCODE_6) {
        dispatchKey(keyCode - KeyEvent.KEYCODE_1);
        return true;
      } else if (keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER) {
        dispatchKey(KEY_CHECK);
        return true;
      } else if (keyCode == KeyEvent.KEYCODE_DEL && mMode == MODE_VISIBLE) {
        dispatchKey(KEY_BACKSPACE);
        return true;
      }
    }
    return super.onKeyDown(keyCode, event);
  }

  private void dispatchKey(int key) {
    if (mMode == MODE_VISIBLE) {
      performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
    }
    playSoundEffect(SoundEffectConstants.CLICK);
    if (mListener == null) return;
    if (key < DIGIT_KEYS) {
      mListener.onDigit((char) ('1' + key));
    } else if (key == KEY_CHECK) {
      mListener.onCheck();
    } else if (key == KEY_BACKSPACE) {
      mListener.onBackspace();
    }
  }

  // --- Accessibility ---------------------------------------------------------------------------

  @Override
  protected boolean dispatchHoverEvent(MotionEvent event) {
    return mA11yHelper.dispatchHoverEvent(event) || super.dispatchHoverEvent(event);
  }

  @Override
  public boolean dispatchKeyEvent(KeyEvent event) {
    return mA11yHelper.dispatchKeyEvent(event) || super.dispatchKeyEvent(event);
  }

  @Override
  protected void onFocusChanged(boolean gainFocus, int direction, @Nullable Rect previouslyFocusedRect) {
    super.onFocusChanged(gainFocus, direction, previouslyFocusedRect);
    mA11yHelper.onFocusChanged(gainFocus, direction, previouslyFocusedRect);
  }

  /** Exposes each key as a virtual button for TalkBack and Switch Access. */
  private final class PadAccessibilityHelper extends ExploreByTouchHelper {
    PadAccessibilityHelper() {
      super(PinPadView.this);
    }

    @Override
    protected int getVirtualViewAt(float x, float y) {
      if (!mInteractive) return INVALID_ID;
      int key = keyAt(x, y);
      return key == KEY_NONE ? INVALID_ID : key;
    }

    @Override
    protected void getVisibleVirtualViews(List<Integer> virtualViewIds) {
      if (!mInteractive) return;
      int last = mMode == MODE_VISIBLE ? KEY_BACKSPACE : KEY_CHECK;
      for (int i = 0; i <= last; i++) virtualViewIds.add(i);
    }

    @Override
    protected void onPopulateNodeForVirtualView(int id, @NonNull AccessibilityNodeInfoCompat node) {
      if (id < DIGIT_KEYS) {
        node.setContentDescription(String.valueOf((char) ('1' + id)));
      } else if (id == KEY_CHECK) {
        node.setContentDescription(getContext().getString(R.string.security_pad_check));
        node.setLongClickable(true);
        node.addAction(AccessibilityNodeInfoCompat.ACTION_LONG_CLICK);
      } else {
        node.setContentDescription(getContext().getString(R.string.security_pad_backspace));
        node.setEnabled(mFilledCount > 0);
      }
      node.setClassName(Button.class.getName());
      node.setClickable(true);
      node.addAction(AccessibilityNodeInfoCompat.ACTION_CLICK);
      Rect bounds = new Rect();
      mKeyRects[id].roundOut(bounds);
      if (bounds.isEmpty()) bounds.set(0, 0, 1, 1);
      node.setBoundsInParent(bounds);
    }

    @Override
    protected boolean onPerformActionForVirtualView(int id, int action, @Nullable Bundle arguments) {
      if (!mInteractive || !isEnabled()) return false;
      if (action == AccessibilityNodeInfoCompat.ACTION_CLICK) {
        dispatchKey(id);
        return true;
      }
      if (action == AccessibilityNodeInfoCompat.ACTION_LONG_CLICK && id == KEY_CHECK) {
        if (mListener != null) mListener.onCheckHeld();
        return true;
      }
      return false;
    }
  }
}
