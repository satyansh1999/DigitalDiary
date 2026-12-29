package io.github.satyanshs.digitaldiary;

import android.content.Context;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Reports swipes to the left and right over its content (the calendar: another month or year).
 * Everything else goes to the content, so taps and scrolling up and down work as usual.
 */
public class SwipeLayout extends FrameLayout {

  interface OnSwipeListener {
    /** @param delta +1 = to the next page, -1 = to the previous one */
    void onSwipe(int delta);
  }

  /** How far a finger has to go. */
  private static final int DISTANCE_DP = 48;

  private final int mTouchSlop;
  private final float mDistance;
  @Nullable private OnSwipeListener mListener;
  private float mDownX, mDownY;

  public SwipeLayout(@NonNull Context context, @Nullable AttributeSet attrs) {
    super(context, attrs);
    mTouchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
    mDistance = DISTANCE_DP * getResources().getDisplayMetrics().density;
  }

  void setOnSwipeListener(@Nullable OnSwipeListener listener) {
    mListener = listener;
  }

  @Override
  public boolean onInterceptTouchEvent(@NonNull MotionEvent event) {
    if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
      mDownX = event.getX();
      mDownY = event.getY();
    } else if (event.getActionMasked() == MotionEvent.ACTION_MOVE && event.getPointerCount() == 1) {
      float x = Math.abs(event.getX() - mDownX), y = Math.abs(event.getY() - mDownY);
      if (x > mTouchSlop && x > 1.5f * y) {
        getParent().requestDisallowInterceptTouchEvent(true);
        return true;
      }
    }
    return false;
  }

  /** Gets the rest of a swipe, and touches that nothing inside wanted. */
  @Override
  public boolean onTouchEvent(@NonNull MotionEvent event) {
    if (event.getActionMasked() == MotionEvent.ACTION_UP) {
      float x = event.getX() - mDownX, y = event.getY() - mDownY;
      if (mListener != null && Math.abs(x) >= mDistance && Math.abs(x) > 1.5f * Math.abs(y)) {
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        mListener.onSwipe(x < 0 != rtl ? +1 : -1);
      } else {
        performClick();
      }
    }
    return true;
  }

  @Override
  public boolean performClick() {
    return super.performClick();
  }
}
