package io.github.satyanshs.digitaldiary;

import android.os.Bundle;
import android.text.Editable;
import android.text.InputFilter;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.inputmethod.EditorInfoCompat;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;

import java.util.Collections;
import java.util.List;

/**
 * The tags of the entry in the editor (child of {@link DayEditFragment}): a field to add one, the
 * added tags (tap × to remove), the #words of the text (fixed, they follow the text) and the
 * diary's tags to choose from, the most recently used first. Typing narrows those down. Every
 * change goes to the editor at once, so there is nothing to confirm; the entry keeps it when it
 * is saved.
 */
public class TagsSheet extends SecureBottomSheet {

  /** Suggestions shown at once. */
  private static final int MAX_SUGGESTIONS = 12;

  private EditText mField;
  private ChipGroup mAdded, mHashtags, mSuggestions;
  private View mAddedLabel, mHashtagsLabel;
  private TextView mSuggestionsLabel;
  /** Every tag of the diary, the most recently used first. */
  private List<TagUse> mKnown = Collections.emptyList();

  @Nullable
  @Override
  public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                           @Nullable Bundle savedInstanceState) {
    return inflater.inflate(R.layout.sheet_tags, container, false);
  }

  @Override
  public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
    super.onViewCreated(view, savedInstanceState);
    mField = view.findViewById(R.id.edit_tag);
    mAdded = view.findViewById(R.id.chips_added_tags);
    mAddedLabel = view.findViewById(R.id.text_added_tags);
    mHashtags = view.findViewById(R.id.chips_hashtags);
    mHashtagsLabel = view.findViewById(R.id.text_hashtags);
    mSuggestions = view.findViewById(R.id.chips_tag_suggestions);
    mSuggestionsLabel = view.findViewById(R.id.text_tag_suggestions);

    // Room for a leading # and spaces that Tags.clean() drops.
    mField.setFilters(new InputFilter[]{new InputFilter.LengthFilter(Tags.MAX_LENGTH + 5)});
    if (PrivacyPrefs.get(requireContext()).isKeyboardLearningOff()) {
      mField.setImeOptions(mField.getImeOptions() | EditorInfoCompat.IME_FLAG_NO_PERSONALIZED_LEARNING);
    }
    mField.addTextChangedListener(new TextWatcher() {
      @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
      @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
      @Override public void afterTextChanged(Editable s) { showSuggestions(); }
    });
    mField.setOnEditorActionListener((v, actionId, event) -> {
      if (actionId != EditorInfo.IME_ACTION_DONE) return false;
      if (!addTyped()) dismiss();
      return true;
    });
    view.findViewById(R.id.button_add_tag).setOnClickListener(v -> addTyped());
    view.findViewById(R.id.button_tags_done).setOnClickListener(v -> {
      addTyped();
      dismiss();
    });

    showTags();
    new ViewModelProvider(this).get(AppViewModel.class).loadTags(
        new DiaryRepository.ResultCallback<List<TagUse>>() {
          @Override
          public void onSuccess(@NonNull List<TagUse> tags) {
            mKnown = tags;
            if (getView() != null) showSuggestions();
          }

          @Override
          public void onError(@NonNull Exception e) {
            // No suggestions; tags can still be typed.
          }
        });
  }

  @NonNull
  private DayEditFragment editor() {
    return (DayEditFragment) requireParentFragment();
  }

  /** Adds what is in the field. @return false if there was nothing to add. */
  private boolean addTyped() {
    String tag = Tags.clean(mField.getText().toString());
    mField.setText(null);
    if (tag == null) return false;
    // Take over the spelling the diary already uses.
    for (TagUse use : mKnown) {
      if (Tags.key(use.tag).equals(Tags.key(tag))) tag = use.tag;
    }
    add(tag);
    return true;
  }

  private void add(@NonNull String tag) {
    List<String> tags = Tags.decode(editor().getTags());
    tags.add(tag);
    editor().setTags(Tags.encode(tags));
    showTags();
  }

  private void remove(@NonNull String tag) {
    List<String> tags = Tags.decode(editor().getTags());
    tags.remove(tag);
    editor().setTags(Tags.encode(tags));
    showTags();
  }

  private void showTags() {
    List<String> added = Tags.decode(editor().getTags());
    mAdded.removeAllViews();
    for (String tag : added) {
      Chip chip = chip(R.layout.item_tag_added, mAdded, tag);
      String description = getString(R.string.tags_remove_description, tag);
      chip.setCloseIconContentDescription(description);
      chip.setOnClickListener(v -> remove(tag));
      chip.setOnCloseIconClickListener(v -> remove(tag));
      chip.setContentDescription(description);
    }
    show(mAddedLabel, mAdded);

    mHashtags.removeAllViews();
    for (String tag : editor().getHashtags()) {
      chip(R.layout.item_tag_fixed, mHashtags, "#" + tag);
    }
    show(mHashtagsLabel, mHashtags);
    showSuggestions();
  }

  private void showSuggestions() {
    String typed = Tags.clean(mField.getText().toString());
    String needle = typed == null ? "" : TextFold.fold(typed);
    List<String> present = Tags.decode(editor().getTags());
    present.addAll(editor().getHashtags());
    mSuggestions.removeAllViews();
    for (TagUse use : mKnown) {
      if (mSuggestions.getChildCount() == MAX_SUGGESTIONS) break;
      if (Tags.contains(present, use.tag) || !TextFold.fold(use.tag).contains(needle)) continue;
      Chip chip = chip(R.layout.item_tag_suggestion, mSuggestions, use.tag);
      chip.setContentDescription(getString(R.string.tags_add_description, use.tag));
      chip.setOnClickListener(v -> {
        mField.setText(null);
        add(use.tag);
      });
    }
    mSuggestionsLabel.setText(needle.isEmpty() ? R.string.tags_recent : R.string.tags_matching);
    show(mSuggestionsLabel, mSuggestions);
  }

  @NonNull
  private static Chip chip(int layout, @NonNull ChipGroup group, @NonNull String text) {
    Chip chip = (Chip) LayoutInflater.from(group.getContext()).inflate(layout, group, false);
    chip.setText(text);
    group.addView(chip);
    return chip;
  }

  private static void show(@NonNull View label, @NonNull ChipGroup group) {
    int visibility = group.getChildCount() == 0 ? View.GONE : View.VISIBLE;
    label.setVisibility(visibility);
    group.setVisibility(visibility);
  }
}
