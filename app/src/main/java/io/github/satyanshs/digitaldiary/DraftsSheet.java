package io.github.satyanshs.digitaldiary;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import java.util.List;
import java.util.Locale;

/**
 * Bottom sheet with all unsaved entries, opened from the home screen's "2 drafts" line
 * ({@link MonthFragment}, which is its parent). Each shows its date and whether it is new, never
 * its text, and can be continued or discarded. The list is read again after a rotation.
 */
public class DraftsSheet extends SecureBottomSheet {
  static final String TAG = "drafts_sheet";
  private static final String REQUEST_DISCARD = "drafts_sheet_discard";

  private AppViewModel mViewModel;

  @Override
  public void onCreate(@Nullable Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);
    mViewModel = new ViewModelProvider(this).get(AppViewModel.class);
    getChildFragmentManager().setFragmentResultListener(REQUEST_DISCARD, this, (key, result) -> {
      if (!ConfirmDialogFragment.isConfirmed(result)) return;
      MonthFragment.discardDraft(mViewModel, ConfirmDialogFragment.payload(result));
      Fragment home = getParentFragment();
      if (home instanceof MonthFragment) ((MonthFragment) home).loadDrafts();
      load();
    });
  }

  @Nullable
  @Override
  public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                           @Nullable Bundle savedInstanceState) {
    return inflater.inflate(R.layout.sheet_drafts, container, false);
  }

  @Override
  public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
    super.onViewCreated(view, savedInstanceState);
    load();
  }

  private void load() {
    mViewModel.getOpenDrafts(new DiaryRepository.ResultCallback<List<EntryDraft>>() {
      @Override
      public void onSuccess(@NonNull List<EntryDraft> drafts) {
        if (getView() == null) return;
        if (drafts.isEmpty()) {
          dismissAllowingStateLoss();
        } else {
          show(drafts);
        }
      }

      @Override
      public void onError(@NonNull Exception e) {
        if (isAdded()) dismissAllowingStateLoss();
      }
    });
  }

  private void show(@NonNull List<EntryDraft> drafts) {
    ViewGroup rows = requireView().findViewById(R.id.rows_drafts);
    rows.removeAllViews();
    LayoutInflater inflater = LayoutInflater.from(rows.getContext());
    for (EntryDraft draft : drafts) {
      View row = inflater.inflate(R.layout.item_draft, rows, false);
      String date = DateLabels.mediumDate(draft.year, draft.month, draft.day, Locale.getDefault());
      ((TextView) row.findViewById(R.id.text_draft_date)).setText(date);
      ((TextView) row.findViewById(R.id.text_draft_kind)).setText(
          draft.entryId == null ? R.string.draft_kind_new : R.string.draft_kind_changed);
      View resume = row.findViewById(R.id.button_draft_continue);
      resume.setContentDescription(getString(R.string.draft_continue_description, date));
      resume.setOnClickListener(v -> resume(draft));
      View discard = row.findViewById(R.id.button_draft_discard);
      discard.setContentDescription(getString(R.string.draft_discard_description, date));
      discard.setOnClickListener(v ->
          MonthFragment.confirmDiscard(getChildFragmentManager(), REQUEST_DISCARD, draft));
      rows.addView(row);
    }
  }

  private void resume(@NonNull EntryDraft draft) {
    Fragment home = getParentFragment();
    if (!(home instanceof MonthFragment) || isStateSaved()) return;
    dismissNow();
    ((MonthFragment) home).continueDraft(draft);
  }
}
