package io.github.satyanshs.digitaldiary;

import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.EditText;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.inputmethod.EditorInfoCompat;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.chip.ChipGroup;

import java.util.Collections;
import java.util.List;

/**
 * The tags to search for (child of {@link SearchFragment}): the diary's tags to tick, the most
 * recently used first, and whether an entry needs any or all of them, or must have none. Every
 * change applies at once.
 */
public class SearchTagsSheet extends SecureBottomSheet {

  /** From this many tags on, there is a field to narrow them down. */
  private static final int MANY_TAGS = 10;

  private SearchViewModel mSearch;
  private EditText mField;
  private View mFieldLayout, mNoMatch;
  private ChipGroup mModes;
  private final TagAdapter mAdapter = new TagAdapter();
  /** True while the mode chips are set from the filter, not by a tap. */
  private boolean mShowingFilter;

  @Nullable
  @Override
  public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                           @Nullable Bundle savedInstanceState) {
    return inflater.inflate(R.layout.sheet_search_tags, container, false);
  }

  @Override
  public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
    super.onViewCreated(view, savedInstanceState);
    mSearch = new ViewModelProvider(requireParentFragment()).get(SearchViewModel.class);
    mField = view.findViewById(R.id.edit_find_tag);
    mFieldLayout = view.findViewById(R.id.layout_find_tag);
    mNoMatch = view.findViewById(R.id.text_no_tag_found);
    mModes = view.findViewById(R.id.chips_tag_mode);
    RecyclerView list = view.findViewById(R.id.list_search_tags);
    list.setAdapter(mAdapter);

    if (PrivacyPrefs.get(requireContext()).isKeyboardLearningOff()) {
      mField.setImeOptions(
          mField.getImeOptions() | EditorInfoCompat.IME_FLAG_NO_PERSONALIZED_LEARNING);
    }
    mField.addTextChangedListener(new TextWatcher() {
      @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
      @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
      @Override public void afterTextChanged(Editable s) { showTags(); }
    });
    mModes.setOnCheckedStateChangeListener((group, checked) -> {
      if (mShowingFilter || checked.isEmpty()) return;
      SearchFilter filter = mSearch.getFilter();
      SearchFilter.TagMode mode = checked.get(0) == R.id.chip_tags_none ? SearchFilter.TagMode.NONE
          : checked.get(0) == R.id.chip_tags_all ? SearchFilter.TagMode.ALL
          : SearchFilter.TagMode.ANY;
      mSearch.setFilter(filter.withTags(filter.tags, mode));
    });
    view.findViewById(R.id.button_search_tags_done).setOnClickListener(v -> dismiss());

    mSearch.getChoices().observe(getViewLifecycleOwner(), choices -> showTags());
    mSearch.getRequest().observe(getViewLifecycleOwner(), request -> {
      mShowingFilter = true;
      switch (request.filter.tagMode) {
        case ALL: mModes.check(R.id.chip_tags_all); break;
        case NONE: mModes.check(R.id.chip_tags_none); break;
        default: mModes.check(R.id.chip_tags_any); break;
      }
      mShowingFilter = false;
      showTags();
    });
  }

  private void showTags() {
    SearchViewModel.Choices choices = mSearch.getChoices().getValue();
    if (choices == null) return;
    String typed = mField.getText().toString();
    List<TagChoice> tags = TagChoice.list(choices.tags, mSearch.getFilter(), typed);
    mAdapter.show(tags);
    mFieldLayout.setVisibility(
        choices.tags.size() >= MANY_TAGS || !typed.isEmpty() ? View.VISIBLE : View.GONE);
    mNoMatch.setVisibility(tags.isEmpty() ? View.VISIBLE : View.GONE);
  }

  private class TagAdapter extends RecyclerView.Adapter<TagHolder> {
    private List<TagChoice> mTags = Collections.emptyList();

    void show(@NonNull List<TagChoice> tags) {
      List<TagChoice> before = mTags;
      mTags = tags;
      // Ticking a tag redraws its row only, so the box can finish its animation.
      if (!sameTags(before, tags)) {
        redraw();
        return;
      }
      for (int i = 0; i < tags.size(); i++) {
        if (before.get(i).chosen != tags.get(i).chosen) notifyItemChanged(i, tags.get(i));
      }
    }

    @SuppressWarnings("NotifyDataSetChanged") // other tags
    private void redraw() {
      notifyDataSetChanged();
    }

    private boolean sameTags(@NonNull List<TagChoice> a, @NonNull List<TagChoice> b) {
      if (a.size() != b.size()) return false;
      for (int i = 0; i < a.size(); i++) {
        if (!a.get(i).tag.equals(b.get(i).tag) || a.get(i).count != b.get(i).count) return false;
      }
      return true;
    }

    @Override
    public int getItemCount() {
      return mTags.size();
    }

    @NonNull
    @Override
    public TagHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
      return new TagHolder((CheckBox) LayoutInflater.from(parent.getContext())
          .inflate(R.layout.item_search_check, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull TagHolder holder, int position) {
      holder.bind(mTags.get(position));
    }
  }

  private class TagHolder extends RecyclerView.ViewHolder {
    private final CheckBox mBox;
    private TagChoice mTag;

    TagHolder(@NonNull CheckBox box) {
      super(box);
      mBox = box;
      box.setOnClickListener(v -> mSearch.setFilter(TagChoice.toggle(mSearch.getFilter(), mTag.tag)));
    }

    void bind(@NonNull TagChoice tag) {
      mTag = tag;
      mBox.setText(tag.count == 0 ? tag.tag
          : getString(R.string.entry_meta_separator, tag.tag, String.valueOf(tag.count)));
      mBox.setContentDescription(tag.count == 0 ? tag.tag : tag.tag + ", "
          + getResources().getQuantityString(R.plurals.entry_count, tag.count, tag.count));
      mBox.setChecked(tag.chosen);
    }
  }
}
