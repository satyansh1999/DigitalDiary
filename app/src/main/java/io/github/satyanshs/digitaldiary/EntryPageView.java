package io.github.satyanshs.digitaldiary;

import android.content.Context;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.ViewConfiguration;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.widget.NestedScrollView;

/**
 * One scrolling page of the reading screen. A finger that moves mostly up or down never turns the
 * page: the pager itself only looks at how far the finger has moved sideways.
 */
public class EntryPageView extends NestedScrollView {

  private final int mTouchSlop;
  private float mDownX, mDownY;
  private boolean mDecided;

  public EntryPageView(@NonNull Context context) {
    this(context, null);
  }

  public EntryPageView(@NonNull Context context, @Nullable AttributeSet attrs) {
    super(context, attrs);
    mTouchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
  }

  @Override
  public boolean dispatchTouchEvent(@NonNull MotionEvent event) {
    if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
      mDownX = event.getX();
      mDownY = event.getY();
      mDecided = false;
    } else if (event.getActionMasked() == MotionEvent.ACTION_MOVE && !mDecided) {
      float x = Math.abs(event.getX() - mDownX);
      float y = Math.abs(event.getY() - mDownY);
      if (Math.max(x, y) > mTouchSlop) {
        mDecided = true;
        if (y > x && getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
      }
    }
    return super.dispatchTouchEvent(event);
  }
}
