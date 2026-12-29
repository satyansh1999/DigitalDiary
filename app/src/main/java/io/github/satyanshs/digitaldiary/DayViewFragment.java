package io.github.satyanshs.digitaldiary;

import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.core.graphics.drawable.DrawableCompat;
import androidx.core.view.MenuProvider;
import androidx.core.widget.TextViewCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.fragment.NavHostFragment;

import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.snackbar.Snackbar;

import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Read-only view of one entry: full date ("Sunday, 20 December 2026"), title, a meta line (mood,
 * word count, reading time), the entry's {@code #tags} as chips and the body (title and body are
 * selectable, so text can be copied). The toolbar has the star (favourite, saved at once with
 * {@link AppViewModel#setFavorite}), an Edit icon ({@link DayEditFragment},
 * {@code editEntryAction}) and Delete in the overflow (asks first with a rotation-safe
 * {@link ConfirmDialogFragment}, then returns to the previous screen).
 *
 * <p>Tapping a tag chip opens the search screen with {@code "#tag"} ({@code searchTagAction}).
 * Tags come from {@link HashtagParser}; word count and reading time from {@link WordCount}.
 *
 * <p>Reached via {@code viewEntryAction} (month screen, search, calendar, home) with the Safe
 * Args argument {@code entryId}. Uses a fragment-scoped {@link AppViewModel}; the Room LiveData
 * re-emits after an edit is saved, so returning from the editor shows the new text (plus an
 * "Entry updated" Snackbar left by the editor).
 */
public class DayViewFragment extends Fragment {
  private static final String REQUEST_DELETE = "view_delete";

  private AppViewModel mViewModel;
  private UUID mEntryId;
  private LiveData<DiaryEntry> mEntryLiveData;
  /** Latest copy of the entry; null until loaded (or after it is deleted). */
  @Nullable
  private DiaryEntry mEntry;
  private TextView mDate, mTitle, mMeta, mBody;
  private ChipGroup mTags;
  /** Tags shown, to skip rebuilding the chips when they did not change. */
  @Nullable
  private List<String> mShownTags;

  @Override
  public void onCreate(@Nullable Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);
    mViewModel = new ViewModelProvider(this).get(AppViewModel.class);
    mEntryId = DayViewFragmentArgs.fromBundle(requireArguments()).getEntryId();
    mEntryLiveData = mViewModel.getEntry(mEntryId);
    getChildFragmentManager().setFragmentResultListener(REQUEST_DELETE, this, (key, result) -> {
      if (ConfirmDialogFragment.isConfirmed(result)) deleteEntry();
    });
  }

  @Nullable
  @Override
  public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                           @Nullable Bundle savedInstanceState) {
    return inflater.inflate(R.layout.fragment_day_view, container, false);
  }

  /** Observes the entry (redraws on every change) and adds the toolbar menu. */
  @Override
  public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
    super.onViewCreated(view, savedInstanceState);
    mDate = view.findViewById(R.id.text_entry_date);
    mTitle = view.findViewById(R.id.text_entry_title);
    mMeta = view.findViewById(R.id.text_entry_meta);
    mTags = view.findViewById(R.id.chips_tags);
    mBody = view.findViewById(R.id.text_entry_body);
    mShownTags = null;

    mEntryLiveData.observe(getViewLifecycleOwner(), entry -> {
      if (entry == null) return; // not loaded yet, or just deleted (this screen is closing)
      mEntry = entry;
      showEntry(entry);
      requireActivity().invalidateMenu();
    });

    requireActivity().addMenuProvider(new MenuProvider() {
      @Override
      public void onCreateMenu(@NonNull Menu menu, @NonNull MenuInflater menuInflater) {
        menuInflater.inflate(R.menu.menu_day_view, menu);
      }

      @Override
      public void onPrepareMenu(@NonNull Menu menu) {
        boolean favorite = mEntry != null && mEntry.isFavorite();
        MenuItem star = menu.findItem(R.id.action_toggle_favorite);
        star.setIcon(favorite ? R.drawable.ic_star : R.drawable.ic_star_border);
        star.setTitle(favorite ? R.string.action_favorite_remove : R.string.action_favorite_add);
        star.setEnabled(mEntry != null);
      }

      @Override
      public boolean onMenuItemSelected(@NonNull MenuItem item) {
        // All actions are ignored until the entry has loaded.
        if (item.getItemId() == R.id.action_edit_entry) {
          if (mEntry != null) {
            DayViewFragmentDirections.EditEntryAction action =
                DayViewFragmentDirections.editEntryAction();
            action.setEntryId(mEntryId);
            NavHelper.navigate(DayViewFragment.this, action);
          }
          return true;
        } else if (item.getItemId() == R.id.action_delete_entry) {
          if (mEntry != null) confirmDelete();
          return true;
        } else if (item.getItemId() == R.id.action_toggle_favorite) {
          if (mEntry != null) toggleFavorite(mEntry);
          return true;
        }
        return false;
      }
    }, getViewLifecycleOwner(), Lifecycle.State.RESUMED);

    // "Entry updated" from the editor.
    NavHelper.showMessages(this, view);
  }

  private void showEntry(@NonNull DiaryEntry entry) {
    Locale locale = Locale.getDefault();
    mDate.setText(DateLabels.fullDate(entry.getYear(), entry.getMonth(), entry.getDay(), locale));
    String title = entry.getDesc() == null ? "" : entry.getDesc().trim();
    mTitle.setText(title.isEmpty() ? getString(R.string.entry_untitled) : title);
    String text = entry.getText() == null ? "" : entry.getText();
    mBody.setText(text);
    mBody.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
    showMeta(entry.getMood(), WordCount.count(text), locale);
    showTags(Tags.of(entry));
  }

  /** "Good · 312 words · 2 min read" with the mood face; just the words line without a mood. */
  private void showMeta(@Nullable Integer mood, int words, @NonNull Locale locale) {
    StringBuilder text = new StringBuilder();
    StringBuilder spoken = new StringBuilder();
    if (mood != null) {
      String moodName = getString(MoodPicker.labelFor(mood));
      text.append(moodName);
      spoken.append(getString(R.string.mood_value_description, moodName));
    }
    if (words > 0) {
      String count = getResources().getQuantityString(R.plurals.word_count, words,
          String.format(locale, "%,d", words));
      int minutes = WordCount.readingMinutes(words);
      String time = getResources().getQuantityString(R.plurals.reading_time, minutes, minutes);
      String wordsAndTime = getString(R.string.entry_meta_separator, count, time);
      text = text.length() == 0 ? new StringBuilder(wordsAndTime)
          : new StringBuilder(getString(R.string.entry_meta_separator, text, wordsAndTime));
      if (spoken.length() > 0) spoken.append(", ");
      spoken.append(count).append(", ").append(time);
    }
    mMeta.setText(text);
    mMeta.setContentDescription(spoken);
    mMeta.setVisibility(text.length() == 0 ? View.GONE : View.VISIBLE);
    Drawable face = null;
    if (mood != null) {
      Drawable icon = AppCompatResources.getDrawable(requireContext(), MoodPicker.iconFor(mood));
      if (icon != null) {
        face = DrawableCompat.wrap(icon).mutate();
        int size = Math.round(20 * getResources().getDisplayMetrics().density);
        face.setBounds(0, 0, size, size);
        DrawableCompat.setTint(face, MaterialColors.getColor(mMeta, androidx.appcompat.R.attr.colorPrimary));
      }
    }
    TextViewCompat.setCompoundDrawablesRelative(mMeta, face, null, null, null);
  }

  /** One chip per tag; tapping it searches for "#tag". */
  private void showTags(@NonNull List<String> tags) {
    if (tags.equals(mShownTags)) return;
    mShownTags = tags;
    mTags.removeAllViews();
    for (String tag : tags) {
      Chip chip = new Chip(requireContext(), null,
          com.google.android.material.R.attr.chipStyle);
      chip.setText(tag);
      chip.setContentDescription(getString(R.string.tag_search_description, tag));
      chip.setOnClickListener(v -> {
        DayViewFragmentDirections.SearchTagAction action = DayViewFragmentDirections.searchTagAction();
        action.setFilter(SearchFilter.NONE.withTags(Collections.singletonList(tag),
            SearchFilter.TagMode.ANY).encode());
        NavHelper.navigate(this, action);
      });
      mTags.addView(chip);
    }
    mTags.setVisibility(tags.isEmpty() ? View.GONE : View.VISIBLE);
  }

  /** Stars/un-stars at once; the LiveData then redraws the icon. */
  private void toggleFavorite(@NonNull DiaryEntry entry) {
    boolean favorite = !entry.isFavorite();
    mViewModel.setFavorite(entry.getId(), favorite, new DiaryRepository.ResultCallback<Boolean>() {
      @Override
      public void onSuccess(@Nullable Boolean exists) {
        View view = getView();
        if (view == null || exists == null || !exists) return;
        NavHelper.snackbar(DayViewFragment.this, view,
            getString(favorite ? R.string.favorite_added : R.string.favorite_removed),
            Snackbar.LENGTH_SHORT).show();
      }

      @Override
      public void onError(@NonNull Exception e) {
        // Nothing changed; the star keeps showing the stored state.
      }
    });
  }

  /** Asks first (survives rotation). */
  private void confirmDelete() {
    ConfirmDialogFragment.builder(REQUEST_DELETE)
        .title(R.string.delete_entry_title)
        .message(R.string.delete_entry_message)
        .positiveButton(R.string.action_delete)
        .destructive(true)
        .show(getChildFragmentManager(), REQUEST_DELETE);
  }

  /** Deletes the entry and returns to the previous screen, which shows "Entry deleted". */
  private void deleteEntry() {
    DiaryEntry entry = mEntry;
    if (entry == null) return;
    mViewModel.delete(entry, new DiaryRepository.ResultCallback<Boolean>() {
      @Override
      public void onSuccess(@Nullable Boolean deleted) {
        if (!isAdded() || getView() == null) return;
        NavHelper.postMessage(DayViewFragment.this, getString(R.string.entry_deleted));
        NavHostFragment.findNavController(DayViewFragment.this).popBackStack();
      }

      @Override
      public void onError(@NonNull Exception e) {
        View view = getView();
        if (view != null) {
          NavHelper.snackbar(DayViewFragment.this, view, getString(R.string.entry_delete_failed),
              Snackbar.LENGTH_LONG).show();
        }
      }
    });
  }
}
