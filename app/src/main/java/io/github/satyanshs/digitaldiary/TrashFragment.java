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
import androidx.annotation.PluralsRes;
import androidx.core.view.MenuProvider;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.snackbar.Snackbar;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

/**
 * Settings &gt; Trash: the deleted entries, last deleted first, with the days until they are
 * deleted for good ({@link Upkeep}). A tap offers Restore and "Delete for good"; the menu has
 * "Restore all" and "Empty trash".
 */
public class TrashFragment extends Fragment {
  private static final String REQUEST_ENTRY = "trashEntry";
  private static final String REQUEST_DELETE = "trashDelete";
  private static final String REQUEST_EMPTY = "trashEmpty";
  private static final String PAYLOAD_ID = "id";

  private AppViewModel mViewModel;
  @NonNull private List<TrashPreview> mTrash = Collections.emptyList();

  @Override
  public void onCreate(@Nullable Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);
    mViewModel = new ViewModelProvider(this).get(AppViewModel.class);
    getChildFragmentManager().setFragmentResultListener(REQUEST_ENTRY, this, (key, result) -> {
      UUID id = id(result);
      if (id == null) return;
      if (ConfirmDialogFragment.isConfirmed(result)) restore(Collections.singletonList(id));
      else if (ConfirmDialogFragment.isNeutral(result)) confirmDelete(id);
    });
    getChildFragmentManager().setFragmentResultListener(REQUEST_DELETE, this, (key, result) -> {
      UUID id = id(result);
      if (id == null || !ConfirmDialogFragment.isConfirmed(result)) return;
      mViewModel.deleteFromTrash(Collections.singletonList(id), report(R.plurals.trash_deleted));
    });
    getChildFragmentManager().setFragmentResultListener(REQUEST_EMPTY, this, (key, result) -> {
      if (ConfirmDialogFragment.isConfirmed(result)) {
        mViewModel.emptyTrash(report(R.plurals.trash_deleted));
      }
    });
  }

  @Nullable
  @Override
  public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                           @Nullable Bundle savedInstanceState) {
    return inflater.inflate(R.layout.fragment_trash, container, false);
  }

  @Override
  public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
    super.onViewCreated(view, savedInstanceState);
    RecyclerView list = view.findViewById(R.id.trash_list);
    View empty = view.findViewById(R.id.trash_empty);
    Adapter adapter = new Adapter();
    list.setAdapter(adapter);
    mViewModel.getTrash().observe(getViewLifecycleOwner(), trash -> {
      mTrash = trash;
      adapter.submitList(trash);
      empty.setVisibility(trash.isEmpty() ? View.VISIBLE : View.GONE);
      requireActivity().invalidateOptionsMenu();
    });
    requireActivity().addMenuProvider(new TrashMenu(), getViewLifecycleOwner(),
        Lifecycle.State.RESUMED);
  }

  private final class TrashMenu implements MenuProvider {
    @Override
    public void onCreateMenu(@NonNull Menu menu, @NonNull MenuInflater inflater) {
      inflater.inflate(R.menu.menu_trash, menu);
    }

    @Override
    public void onPrepareMenu(@NonNull Menu menu) {
      for (int id : new int[] {R.id.action_restore_all, R.id.action_empty_trash}) {
        MenuItem item = menu.findItem(id);
        if (item != null) item.setVisible(!mTrash.isEmpty());
      }
    }

    @Override
    public boolean onMenuItemSelected(@NonNull MenuItem item) {
      if (item.getItemId() == R.id.action_restore_all) {
        List<UUID> ids = new ArrayList<>();
        for (TrashPreview entry : mTrash) ids.add(entry.id);
        restore(ids);
        return true;
      } else if (item.getItemId() == R.id.action_empty_trash) {
        ConfirmDialogFragment.builder(REQUEST_EMPTY)
            .title(R.string.trash_empty_confirm_title)
            .message(getResources().getQuantityString(
                R.plurals.trash_empty_confirm, mTrash.size(), mTrash.size()))
            .positiveButton(R.string.trash_empty_action)
            .destructive(true)
            .show(getChildFragmentManager(), REQUEST_EMPTY);
        return true;
      }
      return false;
    }
  }

  private void offer(@NonNull TrashPreview entry) {
    String text = text(entry.preview);
    ConfirmDialogFragment.builder(REQUEST_ENTRY)
        .title(title(entry))
        .message(text.isEmpty() ? when(entry) : when(entry) + "\n\n" + text)
        .positiveButton(R.string.trash_restore)
        .neutralButton(R.string.trash_delete)
        .payload(payload(entry.id))
        .show(getChildFragmentManager(), REQUEST_ENTRY);
  }

  private void confirmDelete(@NonNull UUID id) {
    ConfirmDialogFragment.builder(REQUEST_DELETE)
        .title(R.string.trash_delete_title)
        .message(R.string.trash_cannot_undo)
        .positiveButton(R.string.trash_delete)
        .destructive(true)
        .payload(payload(id))
        .show(getChildFragmentManager(), REQUEST_DELETE);
  }

  private void restore(@NonNull List<UUID> ids) {
    mViewModel.restoreFromTrash(ids, report(R.plurals.trash_restored));
  }

  /** Says how many entries it was. */
  @NonNull
  private DiaryRepository.ResultCallback<Integer> report(@PluralsRes int done) {
    return new DiaryRepository.ResultCallback<Integer>() {
      @Override
      public void onSuccess(Integer count) {
        if (isAdded()) say(getResources().getQuantityString(done, count, count));
      }

      @Override
      public void onError(Exception e) {
        if (isAdded()) say(getString(R.string.trash_failed));
      }
    };
  }

  private void say(@NonNull String message) {
    View view = getView();
    if (view != null) NavHelper.snackbar(this, view, message, Snackbar.LENGTH_LONG).show();
  }

  @NonNull
  private static Bundle payload(@NonNull UUID id) {
    Bundle payload = new Bundle(1);
    payload.putString(PAYLOAD_ID, id.toString());
    return payload;
  }

  @Nullable
  private static UUID id(@NonNull Bundle result) {
    String id = ConfirmDialogFragment.payload(result).getString(PAYLOAD_ID);
    return id == null ? null : UUID.fromString(id);
  }

  @NonNull
  private String title(@NonNull TrashPreview entry) {
    String title = text(entry.title);
    return title.isEmpty() ? getString(R.string.entry_untitled) : title;
  }

  /** The date and the days left. */
  @NonNull
  private String when(@NonNull TrashPreview entry) {
    Locale locale = Locale.getDefault();
    String date = CalendarGrid.isValidDate(entry.year, entry.month, entry.day)
        ? DateLabels.mediumDate(entry.year, entry.month, entry.day, locale)
        : ExportText.date(entry.year, entry.month, entry.day, locale);
    int days = TrashedEntry.daysLeft(entry.deletedAt, System.currentTimeMillis());
    return date + " · " + getResources().getQuantityString(R.plurals.trash_days_left, days, days);
  }

  @NonNull
  private static String text(@Nullable String text) {
    return text == null ? "" : text.trim();
  }

  private final class Adapter extends ListAdapter<TrashPreview, Row> {
    Adapter() {
      super(new DiffUtil.ItemCallback<TrashPreview>() {
        @Override
        public boolean areItemsTheSame(@NonNull TrashPreview a, @NonNull TrashPreview b) {
          return a.id.equals(b.id);
        }

        @Override
        public boolean areContentsTheSame(@NonNull TrashPreview a, @NonNull TrashPreview b) {
          return a.deletedAt == b.deletedAt && Objects.equals(a.title, b.title)
              && Objects.equals(a.preview, b.preview)
              && Days.number(a.year, a.month, a.day) == Days.number(b.year, b.month, b.day);
        }
      });
    }

    @NonNull
    @Override
    public Row onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
      return new Row(LayoutInflater.from(parent.getContext())
          .inflate(R.layout.item_trash, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull Row row, int position) {
      TrashPreview entry = getItem(position);
      row.when.setText(when(entry));
      row.title.setText(title(entry));
      String preview = text(entry.preview);
      row.preview.setText(preview.replace('\n', ' '));
      row.preview.setVisibility(preview.isEmpty() ? View.GONE : View.VISIBLE);
      row.itemView.setOnClickListener(v -> offer(entry));
    }
  }

  private static final class Row extends RecyclerView.ViewHolder {
    final TextView when;
    final TextView title;
    final TextView preview;

    Row(@NonNull View view) {
      super(view);
      when = view.findViewById(R.id.trash_when);
      title = view.findViewById(R.id.trash_title);
      preview = view.findViewById(R.id.trash_preview);
    }
  }
}
