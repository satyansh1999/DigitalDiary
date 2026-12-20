package io.github.satyanshs.digitaldiary;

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
import androidx.core.view.MenuProvider;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.fragment.NavHostFragment;

import java.util.Locale;
import java.util.UUID;

/**
 * Read-only view of one entry: full date ("Sunday, 20 December 2026"), title and body (both
 * selectable, so text can be copied). The toolbar has an Edit icon ({@link DayEditFragment},
 * {@code editEntryAction}) and Delete in the overflow (asks first, then returns to the month).
 *
 * <p>Reached from {@link DayFragment} via {@code viewEntryAction} with the Safe Args argument
 * {@code entryId}. Uses a fragment-scoped {@link AppViewModel}; the Room LiveData re-emits after
 * an edit is saved, so returning from the editor shows the new text (plus an "Entry updated"
 * Snackbar left by the editor).
 */
public class DayViewFragment extends Fragment {
  private AppViewModel mViewModel;
  private UUID mEntryId;
  private LiveData<DiaryEntry> mEntryLiveData;
  /** Latest copy of the entry; null until loaded (or after it is deleted). */
  @Nullable
  private DiaryEntry mEntry;
  private TextView mDate, mTitle, mBody;

  @Override
  public void onCreate(@Nullable Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);
    mViewModel = new ViewModelProvider(this).get(AppViewModel.class);
    mEntryId = DayViewFragmentArgs.fromBundle(requireArguments()).getEntryId();
    mEntryLiveData = mViewModel.getEntry(mEntryId);
  }

  @Nullable
  @Override
  public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                           @Nullable Bundle savedInstanceState) {
    return inflater.inflate(R.layout.fragment_day_view, container, false);
  }

  /** Observes the entry (redraws on every change) and adds the Edit/Delete toolbar menu. */
  @Override
  public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
    super.onViewCreated(view, savedInstanceState);
    mDate = view.findViewById(R.id.text_entry_date);
    mTitle = view.findViewById(R.id.text_entry_title);
    mBody = view.findViewById(R.id.text_entry_body);

    mEntryLiveData.observe(getViewLifecycleOwner(), entry -> {
      if (entry == null) return; // not loaded yet, or just deleted (this screen is closing)
      mEntry = entry;
      showEntry(entry);
    });

    requireActivity().addMenuProvider(new MenuProvider() {
      @Override
      public void onCreateMenu(@NonNull Menu menu, @NonNull MenuInflater menuInflater) {
        menuInflater.inflate(R.menu.menu_day_view, menu);
      }

      @Override
      public boolean onMenuItemSelected(@NonNull MenuItem item) {
        // Both actions are ignored until the entry has loaded.
        if (item.getItemId() == R.id.action_edit_entry) {
          if (mEntry != null) {
            DayViewFragmentDirections.EditEntryAction action =
                DayViewFragmentDirections.editEntryAction(mEntry.getGroup());
            action.setEntryId(mEntryId);
            NavHelper.navigate(DayViewFragment.this, action);
          }
          return true;
        } else if (item.getItemId() == R.id.action_delete_entry) {
          if (mEntry != null) confirmDelete(mEntry);
          return true;
        }
        return false;
      }
    }, getViewLifecycleOwner(), Lifecycle.State.RESUMED);

    // "Entry updated" from the editor.
    NavHelper.showMessages(this, view);
  }

  private void showEntry(@NonNull DiaryEntry entry) {
    mDate.setText(DateLabels.fullDate(entry.getYear(), entry.getMonth(), entry.getDay(), Locale.getDefault()));
    String title = entry.getDesc() == null ? "" : entry.getDesc().trim();
    mTitle.setText(title.isEmpty() ? getString(R.string.entry_untitled) : title);
    mBody.setText(entry.getText());
    mBody.setVisibility(entry.getText() == null || entry.getText().isEmpty() ? View.GONE : View.VISIBLE);
  }

  /** Asks, then deletes the entry and returns to the month, which shows "Entry deleted". */
  private void confirmDelete(@NonNull DiaryEntry entry) {
    Dialogs.show(Dialogs.destructive(requireContext())
        .setTitle(R.string.delete_entry_title)
        .setMessage(R.string.delete_entry_message)
        .setNegativeButton(R.string.action_cancel, null)
        .setPositiveButton(R.string.action_delete, (dialog, which) -> {
          mViewModel.delete(entry);
          NavHelper.postMessage(this, getString(R.string.entry_deleted));
          NavHostFragment.findNavController(this).popBackStack();
        }));
  }
}
