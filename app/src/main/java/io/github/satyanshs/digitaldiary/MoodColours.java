package io.github.satyanshs.digitaldiary;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;

import androidx.annotation.ColorInt;
import androidx.annotation.ColorRes;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.drawable.DrawableCompat;
import androidx.appcompat.content.res.AppCompatResources;

/**
 * The colours of the moods in the calendar and in a saved PDF, from warm red (1, Awful) to green
 * (5, Great). They are the same in every colour theme, light and dark ({@code colors_calendar.xml}).
 */
final class MoodColours {

  @ColorRes
  private static final int[] COLOURS = {R.color.mood_1, R.color.mood_2, R.color.mood_3,
      R.color.mood_4, R.color.mood_5};

  private MoodColours() {}

  /** @param mood 1 to 5 */
  @ColorInt
  static int of(@NonNull Context context, int mood) {
    return ContextCompat.getColor(context, COLOURS[mood - DiaryEntry.MOOD_MIN]);
  }

  /** For text and faces on {@link #of}. */
  @ColorInt
  static int on(@NonNull Context context) {
    return ContextCompat.getColor(context, R.color.on_mood);
  }

  /** A filled circle. */
  @NonNull
  static Drawable circle(@ColorInt int colour) {
    GradientDrawable circle = new GradientDrawable();
    circle.setShape(GradientDrawable.OVAL);
    circle.setColor(colour);
    return circle;
  }

  /** An empty circle: written, but without a mood. */
  @NonNull
  static Drawable outline(@NonNull Context context, @ColorInt int colour) {
    GradientDrawable circle = new GradientDrawable();
    circle.setShape(GradientDrawable.OVAL);
    circle.setStroke(Math.round(1.5f * context.getResources().getDisplayMetrics().density), colour);
    return circle;
  }

  /** The face of a mood on a circle of its colour. */
  @NonNull
  static Drawable face(@NonNull Context context, int mood) {
    Drawable face = DrawableCompat.wrap(
        AppCompatResources.getDrawable(context, MoodPicker.iconFor(mood)).mutate());
    DrawableCompat.setTintList(face, ColorStateList.valueOf(on(context)));
    return new LayerDrawable(new Drawable[]{circle(of(context, mood)), face});
  }
}
