package io.github.satyanshs.digitaldiary;

import android.annotation.SuppressLint;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.ViewCompat;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.checkbox.MaterialCheckBox;

/**
 * Chooses which cards Statistics shows and in which order: a tick for each card and a handle to
 * drag it by; TalkBack has "Move up" and "Move down". Every change is stored at once, and the
 * screen behind follows.
 */
public class StatsCardsSheet extends SecureBottomSheet {

  private StatsViewModel mState;
  /** As the list shows it; during a drag ahead of what is stored. */
  private StatsLayout mLayout;
  private final Cards mAdapter = new Cards();
  private final ItemTouchHelper mDrag = new ItemTouchHelper(
      new ItemTouchHelper.SimpleCallback(ItemTouchHelper.UP | ItemTouchHelper.DOWN, 0) {
        @Override
        public boolean onMove(@NonNull RecyclerView list, @NonNull RecyclerView.ViewHolder dragged,
                              @NonNull RecyclerView.ViewHolder target) {
          return move(dragged.getBindingAdapterPosition(), target.getBindingAdapterPosition());
        }

        @Override
        public void onSwiped(@NonNull RecyclerView.ViewHolder holder, int direction) {}

        @Override
        public void clearView(@NonNull RecyclerView list, @NonNull RecyclerView.ViewHolder holder) {
          super.clearView(list, holder);
          store();
        }
      });

  @Override
  public void onCreate(@Nullable Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);
    mState = new ViewModelProvider(requireParentFragment()).get(StatsViewModel.class);
    mLayout = mState.getLayout().getValue();
  }

  @Nullable
  @Override
  public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                           @Nullable Bundle savedInstanceState) {
    return inflater.inflate(R.layout.sheet_stats_cards, container, false);
  }

  @Override
  public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
    super.onViewCreated(view, savedInstanceState);
    RecyclerView list = view.findViewById(R.id.list_stats_cards);
    list.setAdapter(mAdapter);
    mDrag.attachToRecyclerView(list);
  }

  private boolean move(int from, int to) {
    int count = mAdapter.getItemCount();
    if (from < 0 || to < 0 || from >= count || to >= count) return false;
    mLayout = mLayout.move(from, to);
    mAdapter.notifyItemMoved(from, to);
    return true;
  }

  private void store() {
    if (mLayout.write().equals(mState.getLayout().getValue().write())) return;
    mState.setLayout(mLayout);
    // The rows say their place; not during the layout pass in which a drag ends.
    View view = getView();
    if (view != null) view.post(() -> mAdapter.notifyItemRangeChanged(0, mAdapter.getItemCount()));
  }

  private final class Holder extends RecyclerView.ViewHolder {
    final MaterialCheckBox check;

    @SuppressLint("ClickableViewAccessibility") // TalkBack has actions for moving
    Holder(@NonNull View view) {
      super(view);
      check = view.findViewById(R.id.check_stats_card);
      view.findViewById(R.id.handle_stats_card).setOnTouchListener((v, event) -> {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) mDrag.startDrag(this);
        return false;
      });
      ViewCompat.addAccessibilityAction(check, getString(R.string.stats_move_up),
          (v, arguments) -> step(-1));
      ViewCompat.addAccessibilityAction(check, getString(R.string.stats_move_down),
          (v, arguments) -> step(+1));
    }

    private boolean step(int delta) {
      int place = getBindingAdapterPosition();
      if (!move(place, place + delta)) return false;
      store();
      return true;
    }
  }

  private final class Cards extends RecyclerView.Adapter<Holder> {
    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
      return new Holder(LayoutInflater.from(parent.getContext())
          .inflate(R.layout.item_stats_card, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull Holder holder, int position) {
      StatsLayout.Card card = mLayout.order().get(position);
      holder.check.setOnCheckedChangeListener(null);
      holder.check.setText(card.name);
      holder.check.setChecked(mLayout.isShown(card));
      holder.check.setContentDescription(getString(R.string.stats_card_place, getString(card.name),
          position + 1, getItemCount()));
      holder.check.setOnCheckedChangeListener((v, checked) -> {
        mLayout = mLayout.withShown(card, checked);
        mState.setLayout(mLayout);
      });
    }

    @Override
    public int getItemCount() {
      return StatsLayout.Card.values().length;
    }
  }
}
