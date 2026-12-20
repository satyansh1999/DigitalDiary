package io.github.satyanshs.digitaldiary;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.util.AttributeSet;
import android.view.Gravity;
import android.widget.LinearLayout;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.view.ViewCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.color.MaterialColors;

/**
 * Optional mood of an entry (editor): five face buttons from "Awful" (1) to "Great" (5). Tap a
 * face to select it, tap the selected face again to clear the mood. Only one can be selected.
 *
 * <p>Each face is a checkable 48 dp icon button with a content description ("Mood: Good") and a
 * state description ("Selected"); the selected one is filled with {@code colorPrimaryContainer},
 * the others are plain {@code colorOnSurfaceVariant} icons, so it works in every palette, light
 * and dark. The owner keeps the value across rotation ({@link #getMood()} / {@link #setMood}).
 *
 * <p>{@link #iconFor} and {@link #labelFor} give the drawable and name of a mood for other
 * screens (entry cards, entry view).
 */
public class MoodPicker extends LinearLayout {

  /** Called when the user changes the mood (not by {@link #setMood}). */
  public interface OnMoodChangedListener {
    void onMoodChanged(@Nullable Integer mood);
  }

  private static final int[] ICONS = {
      R.drawable.ic_mood_1, R.drawable.ic_mood_2, R.drawable.ic_mood_3,
      R.drawable.ic_mood_4, R.drawable.ic_mood_5};
  private static final int[] LABELS = {
      R.string.mood_1, R.string.mood_2, R.string.mood_3, R.string.mood_4, R.string.mood_5};

  private final MaterialButton[] mButtons = new MaterialButton[ICONS.length];
  @Nullable
  private Integer mMood;
  @Nullable
  private OnMoodChangedListener mListener;

  public MoodPicker(@NonNull Context context) {
    this(context, null);
  }

  public MoodPicker(@NonNull Context context, @Nullable AttributeSet attrs) {
    super(context, attrs);
    setOrientation(HORIZONTAL);
    setGravity(Gravity.CENTER_VERTICAL);
    setContentDescription(context.getString(R.string.mood_picker_description));

    int size = Math.round(48 * getResources().getDisplayMetrics().density);
    int selectedBackground = MaterialColors.getColor(this,
        com.google.android.material.R.attr.colorPrimaryContainer);
    int selectedIcon = MaterialColors.getColor(this,
        com.google.android.material.R.attr.colorOnPrimaryContainer);
    int icon = MaterialColors.getColor(this,
        com.google.android.material.R.attr.colorOnSurfaceVariant);
    int[][] states = {{android.R.attr.state_checked}, {}};
    ColorStateList backgrounds = new ColorStateList(states, new int[]{selectedBackground, Color.TRANSPARENT});
    ColorStateList icons = new ColorStateList(states, new int[]{selectedIcon, icon});

    for (int i = 0; i < ICONS.length; i++) {
      final int mood = i + DiaryEntry.MOOD_MIN;
      MaterialButton button = new MaterialButton(context, null,
          com.google.android.material.R.attr.materialIconButtonStyle);
      button.setIconResource(ICONS[i]);
      button.setCheckable(true);
      button.setBackgroundTintList(backgrounds);
      button.setIconTint(icons);
      button.setContentDescription(
          context.getString(R.string.mood_button_description, context.getString(LABELS[i])));
      button.setOnClickListener(v -> onFaceClicked(mood));
      addView(button, new LayoutParams(size, size));
      mButtons[i] = button;
    }
    refresh();
  }

  /** @return the selected mood (1-5), or null. */
  @Nullable
  public Integer getMood() {
    return mMood;
  }

  /** Selects {@code mood} (1-5) or clears it (null, or out of range). Does not call the listener. */
  public void setMood(@Nullable Integer mood) {
    mMood = mood != null && DiaryEntry.isValidMood(mood) ? mood : null;
    refresh();
  }

  public void setOnMoodChangedListener(@Nullable OnMoodChangedListener listener) {
    mListener = listener;
  }

  @Override
  public void setEnabled(boolean enabled) {
    super.setEnabled(enabled);
    for (MaterialButton button : mButtons) button.setEnabled(enabled);
  }

  private void onFaceClicked(int mood) {
    mMood = mMood != null && mMood == mood ? null : mood;
    refresh();
    if (mListener != null) mListener.onMoodChanged(mMood);
  }

  private void refresh() {
    for (int i = 0; i < mButtons.length; i++) {
      boolean selected = mMood != null && mMood == i + DiaryEntry.MOOD_MIN;
      mButtons[i].setChecked(selected);
      ViewCompat.setStateDescription(mButtons[i], getContext().getString(
          selected ? R.string.mood_state_selected : R.string.mood_state_not_selected));
    }
  }

  /** @return the face drawable of {@code mood} (1-5). */
  @DrawableRes
  public static int iconFor(int mood) {
    return ICONS[clamp(mood) - DiaryEntry.MOOD_MIN];
  }

  /** @return the name of {@code mood} (1-5), e.g. "Good". */
  @StringRes
  public static int labelFor(int mood) {
    return LABELS[clamp(mood) - DiaryEntry.MOOD_MIN];
  }

  private static int clamp(int mood) {
    return Math.max(DiaryEntry.MOOD_MIN, Math.min(DiaryEntry.MOOD_MAX, mood));
  }
}
