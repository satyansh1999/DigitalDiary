package io.github.satyanshs.digitaldiary;

import android.Manifest;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import androidx.core.content.ContextCompat;
import androidx.core.view.MenuProvider;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.fragment.NavHostFragment;
import androidx.preference.PreferenceManager;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.datepicker.MaterialDatePicker;
import com.google.android.material.snackbar.Snackbar;

import java.util.Calendar;
import java.util.Locale;
import java.util.UUID;

/**
 * Editor for a new or existing entry: a date button, a single-line title and a body that fills
 * the rest of the screen (tapping anywhere below the text focuses it). The toolbar has Save (✓)
 * and, when editing, Delete in the overflow.
 *
 * <p>Safe Args (nav_graph.xml): {@code folderId} = the month the entry belongs to;
 * {@code entryId} = the entry to edit, or {@code null} for a new entry. Opened from
 * {@link DayFragment} ({@code addEntryAction}, {@code editEntryAction}) and
 * {@link DayViewFragment} ({@code editEntryAction}).
 *
 * <ul>
 *   <li><b>Date:</b> the button opens a {@link MaterialDatePicker} on the current date. A new
 *       entry defaults to today if today is in the month, otherwise the 1st of the month
 *       ({@link DateLabels#defaultEntryDate}). The picker works in UTC milliseconds; see
 *       {@link DateLabels#toUtcMillis}. The date lives in instance fields saved in the instance
 *       state. The entry stays in its month even if a date in another month is picked; the
 *       month screen then shows its full date.</li>
 *   <li><b>Save:</b> inserts or updates the row (background thread), goes back and leaves
 *       "Entry added" / "Entry updated" for the previous screen ({@link NavHelper#postMessage}).
 *       A new entry with no title and no text is simply discarded.</li>
 *   <li><b>Unsaved changes:</b> while the form differs from what was loaded, Back and the
 *       toolbar Up arrow (which {@link MainActivity} routes through Back) ask "Discard
 *       changes?".</li>
 *   <li><b>Loading:</b> the form is filled once, when the entry (edit) or the month (new, for the
 *       default date) has loaded; later DB emissions never overwrite what the user is typing.
 *       Until then Save is ignored and the date and mic buttons are disabled.</li>
 *   <li><b>Dictation</b> (Android 13+ with an on-device recogniser, otherwise the mic button is
 *       hidden): tap the mic to start, tap again to stop. {@link DictationController} runs the
 *       on-device recogniser; live text shows above the body and each final phrase is inserted at
 *       the cursor of the focused field (title or body; body if neither) by
 *       {@link DictationText}. The first tap explains and requests {@code RECORD_AUDIO}; when it is
 *       permanently denied, a dialog offers the app's settings page (opened under
 *       {@link AppLock#launchExternal}, so returning does not ask for the PIN). Dictation is
 *       cancelled in {@link #onPause} (navigation, rotation, background, re-lock): phrases already
 *       inserted stay, the phrase in progress is dropped. Nothing is saved until Save.</li>
 * </ul>
 */
public class DayEditFragment extends Fragment {
  private static final String STATE_DAY = "day", STATE_MONTH = "month", STATE_YEAR = "year";
  private static final String STATE_LOADED = "loaded";
  private static final String STATE_INITIAL_TITLE = "initialTitle", STATE_INITIAL_BODY = "initialBody";
  private static final String STATE_INITIAL_DATE = "initialDate";
  private static final String TAG_DATE_PICKER = "datePicker";

  private AppViewModel mViewModel;
  private UUID mFolderId;
  /** Entry being edited; null for a new entry. */
  @Nullable
  private UUID mEntryId;
  /** Latest copy of the entry being edited; null for a new entry or until loaded. */
  @Nullable
  private DiaryEntry mEntry;

  /** Selected date (month 0-based). */
  private int mDay, mMonth, mYear;
  /** True once the form holds its starting values (loaded from the DB or restored). */
  private boolean mLoaded;
  /** What the form started with, to detect unsaved changes. */
  private String mInitialTitle = "", mInitialBody = "";
  private long mInitialDate;

  private EditText mTitle, mBody;
  private MaterialButton mDateButton;
  /** Dictation mic button; gone when dictation is unavailable. */
  private MaterialButton mDictateButton;
  /** Live (partial) dictated text. */
  private TextView mDictationPartial;
  /** The field dictation writes into: the last one that had focus. */
  private EditText mDictationTarget;
  /** Null below API 33 or when no on-device recogniser exists, and outside the view's lifetime. */
  @Nullable
  private DictationController mDictation;
  /** Pulses the mic button while listening. */
  @Nullable
  private ObjectAnimator mPulse;
  /** Asks for RECORD_AUDIO; registered in onCreate. */
  private ActivityResultLauncher<String> mMicPermissionLauncher;
  /** Opens the app's system settings page (for a permanently denied permission). */
  private ActivityResultLauncher<Intent> mAppSettingsLauncher;
  /**
   * Set when the permission was just granted: results arrive while the fragment is only started,
   * so dictation begins in {@link #onResume}.
   */
  private boolean mStartDictationOnResume;
  /** Enabled while there are unsaved changes: Back then asks "Discard changes?". */
  private final OnBackPressedCallback mDiscardCallback = new OnBackPressedCallback(false) {
    @Override
    public void handleOnBackPressed() {
      confirmDiscard();
    }
  };

  @Override
  public void onCreate(@Nullable Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);
    mViewModel = new ViewModelProvider(this).get(AppViewModel.class);
    DayEditFragmentArgs args = DayEditFragmentArgs.fromBundle(requireArguments());
    mFolderId = args.getFolderId();
    mEntryId = args.getEntryId();
    if (savedInstanceState != null) {
      mDay = savedInstanceState.getInt(STATE_DAY);
      mMonth = savedInstanceState.getInt(STATE_MONTH);
      mYear = savedInstanceState.getInt(STATE_YEAR);
      mLoaded = savedInstanceState.getBoolean(STATE_LOADED);
      mInitialTitle = savedInstanceState.getString(STATE_INITIAL_TITLE, "");
      mInitialBody = savedInstanceState.getString(STATE_INITIAL_BODY, "");
      mInitialDate = savedInstanceState.getLong(STATE_INITIAL_DATE);
    }
    // The date picker's window must be marked secure before it is first shown. MaterialDatePicker
    // is final (no onCreateDialog override), but its dialog already exists when its view has been
    // created, which is before onStart() shows it. Registered here so a picker restored after
    // rotation is covered too.
    getChildFragmentManager().registerFragmentLifecycleCallbacks(
        new FragmentManager.FragmentLifecycleCallbacks() {
          @Override
          public void onFragmentViewCreated(@NonNull FragmentManager fm, @NonNull Fragment f,
                                            @NonNull View v, @Nullable Bundle savedInstanceState) {
            if (f instanceof DialogFragment) SecureWindows.apply(((DialogFragment) f).getDialog());
          }
        }, false);

    // Dictation permission. The system permission dialog can stop the Activity on some versions,
    // so the request runs under AppLock.launchExternal and the result withdraws the skip.
    mMicPermissionLauncher = registerForActivityResult(
        new ActivityResultContracts.RequestPermission(), granted -> {
          AppLock.cancelSkipNextLock();
          onMicPermissionResult(granted);
        });
    mAppSettingsLauncher = registerForActivityResult(
        new ActivityResultContracts.StartActivityForResult(),
        result -> AppLock.cancelSkipNextLock());
  }

  @Nullable
  @Override
  public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                           @Nullable Bundle savedInstanceState) {
    return inflater.inflate(R.layout.fragment_day_edit, container, false);
  }

  @Override
  public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
    super.onViewCreated(view, savedInstanceState);
    boolean isNew = mEntryId == null;
    NavHelper.setTitle(this, getString(isNew ? R.string.title_new_entry : R.string.title_edit_entry));

    mTitle = view.findViewById(R.id.edit_entry_title);
    mBody = view.findViewById(R.id.edit_entry_body);
    mDateButton = view.findViewById(R.id.button_entry_date);
    mDateButton.setOnClickListener(v -> showDatePicker());

    TextWatcher watcher = new TextWatcher() {
      @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
      @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
      @Override public void afterTextChanged(Editable s) { updateDiscardCallback(); }
    };
    mTitle.addTextChangedListener(watcher);
    mBody.addTextChangedListener(watcher);
    setUpDictation(view);
    requireActivity().getOnBackPressedDispatcher().addCallback(getViewLifecycleOwner(), mDiscardCallback);

    // A picker restored after rotation lost its listeners; attach them again.
    MaterialDatePicker<?> picker =
        (MaterialDatePicker<?>) getChildFragmentManager().findFragmentByTag(TAG_DATE_PICKER);
    if (picker != null) attachDatePicker(picker);

    if (mLoaded) {
      // Restored: the EditTexts restore their own text; the date comes from the saved state.
      showDate();
    } else {
      mDateButton.setEnabled(false);
      mDictateButton.setEnabled(false);
      if (isNew) {
        // Wait for the month to pick the default date, then focus the title.
        mViewModel.getEntry(mFolderId).observe(getViewLifecycleOwner(), folder -> {
          if (folder == null || mLoaded) return;
          Calendar today = Calendar.getInstance();
          int[] date = DateLabels.defaultEntryDate(folder.getYear(), folder.getMonth(),
              today.get(Calendar.YEAR), today.get(Calendar.MONTH), today.get(Calendar.DAY_OF_MONTH));
          fillForm("", "", date[0], date[1], date[2]);
          mTitle.requestFocus();
          showKeyboard(mTitle);
        });
      }
    }
    if (!isNew) {
      mViewModel.getEntry(mEntryId).observe(getViewLifecycleOwner(), entry -> {
        mEntry = entry;
        if (entry != null && !mLoaded) {
          fillForm(entry.getText(), entry.getDesc(), entry.getYear(), entry.getMonth(), entry.getDay());
        }
        requireActivity().invalidateMenu();
      });
    }

    requireActivity().addMenuProvider(new MenuProvider() {
      @Override
      public void onCreateMenu(@NonNull Menu menu, @NonNull MenuInflater menuInflater) {
        menuInflater.inflate(R.menu.menu_day_edit, menu);
      }

      @Override
      public void onPrepareMenu(@NonNull Menu menu) {
        menu.findItem(R.id.action_delete_entry).setVisible(mEntryId != null);
      }

      @Override
      public boolean onMenuItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == R.id.action_save_entry) {
          save();
          return true;
        } else if (item.getItemId() == R.id.action_delete_entry) {
          confirmDelete();
          return true;
        }
        return false;
      }
    }, getViewLifecycleOwner(), Lifecycle.State.RESUMED);
    updateDiscardCallback();
  }

  @Override
  public void onResume() {
    super.onResume();
    if (mStartDictationOnResume) {
      mStartDictationOnResume = false;
      startDictation();
    }
  }

  @Override
  public void onPause() {
    super.onPause();
    // Navigation away, rotation, Home and the re-lock screen all pause first (R9).
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && mDictation != null) {
      mDictation.cancel();
    }
  }

  @Override
  public void onDestroyView() {
    super.onDestroyView();
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && mDictation != null) {
      mDictation.release();
    }
    mDictation = null;
    stopPulse();
  }

  @Override
  public void onSaveInstanceState(@NonNull Bundle outState) {
    super.onSaveInstanceState(outState);
    outState.putInt(STATE_DAY, mDay);
    outState.putInt(STATE_MONTH, mMonth);
    outState.putInt(STATE_YEAR, mYear);
    outState.putBoolean(STATE_LOADED, mLoaded);
    outState.putString(STATE_INITIAL_TITLE, mInitialTitle);
    outState.putString(STATE_INITIAL_BODY, mInitialBody);
    outState.putLong(STATE_INITIAL_DATE, mInitialDate);
  }

  /** Puts the starting values into the form and remembers them for change detection. */
  private void fillForm(@Nullable String body, @Nullable String title, int year, int month, int day) {
    mInitialTitle = title == null ? "" : title;
    mInitialBody = body == null ? "" : body;
    mYear = year;
    mMonth = month;
    mDay = day;
    mInitialDate = DateLabels.toUtcMillis(year, month, day);
    mTitle.setText(mInitialTitle);
    mBody.setText(mInitialBody);
    mLoaded = true;
    showDate();
    updateDiscardCallback();
  }

  /** Shows the selected date on the button ("Sun, 20 Dec 2026") and enables it (and the mic). */
  private void showDate() {
    String label = DateLabels.mediumDate(mYear, mMonth, mDay, Locale.getDefault());
    mDateButton.setText(label);
    mDateButton.setContentDescription(getString(R.string.entry_date_description, label));
    mDateButton.setEnabled(true);
    mDictateButton.setEnabled(true);
  }

  /** @return true if the title, body or date differ from what the form started with. */
  private boolean hasUnsavedChanges() {
    return mLoaded && (!mTitle.getText().toString().equals(mInitialTitle)
        || !mBody.getText().toString().equals(mInitialBody)
        || DateLabels.toUtcMillis(mYear, mMonth, mDay) != mInitialDate);
  }

  private void updateDiscardCallback() {
    mDiscardCallback.setEnabled(hasUnsavedChanges());
  }

  /** Opens the date picker on the selected date (once; ignores repeated taps). */
  private void showDatePicker() {
    if (!mLoaded || getChildFragmentManager().findFragmentByTag(TAG_DATE_PICKER) != null) return;
    MaterialDatePicker<Long> picker = MaterialDatePicker.Builder.datePicker()
        .setTitleText(R.string.entry_date_picker_title)
        .setSelection(DateLabels.toUtcMillis(mYear, mMonth, mDay))
        .build();
    attachDatePicker(picker);
    picker.show(getChildFragmentManager(), TAG_DATE_PICKER);
  }

  /**
   * Receives the picked date. (The picker's window is marked secure by the callback registered
   * in {@link #onCreate}.)
   */
  private void attachDatePicker(@NonNull MaterialDatePicker<?> picker) {
    picker.addOnPositiveButtonClickListener(selection -> {
      if (!(selection instanceof Long)) return;
      int[] date = DateLabels.fromUtcMillis((Long) selection);
      mYear = date[0];
      mMonth = date[1];
      mDay = date[2];
      showDate();
      updateDiscardCallback();
    });
  }

  // ===== Dictation =====

  /** Shows the mic button if on-device dictation is available, and tracks the focused field. */
  private void setUpDictation(@NonNull View view) {
    mDictateButton = view.findViewById(R.id.button_dictate);
    mDictationPartial = view.findViewById(R.id.dictation_partial);
    mDictationTarget = mBody;
    View.OnFocusChangeListener focus = (v, hasFocus) -> {
      if (hasFocus) mDictationTarget = (EditText) v;
    };
    mTitle.setOnFocusChangeListener(focus);
    mBody.setOnFocusChangeListener(focus);
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
        || !DictationController.isAvailable(requireContext())) {
      mDictateButton.setVisibility(View.GONE);
      return;
    }
    mDictation = new DictationController(requireContext(), new DictationListener());
    mDictateButton.setVisibility(View.VISIBLE);
    mDictateButton.setOnClickListener(v -> onDictateClicked());
    showDictationState(false);
  }

  private void onDictateClicked() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || mDictation == null || !mLoaded) {
      return;
    }
    if (mDictation.isListening()) {
      mDictation.stop();
    } else if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.RECORD_AUDIO)
        == PackageManager.PERMISSION_GRANTED) {
      startDictation();
    } else {
      // Explain first (also before the very first request: this is a private diary), then ask.
      hideKeyboard();
      Dialogs.show(Dialogs.builder(requireContext())
          .setTitle(R.string.dictation_permission_title)
          .setMessage(R.string.dictation_permission_message)
          .setNegativeButton(R.string.action_cancel, null)
          .setPositiveButton(R.string.dictation_action_continue, (d, w) -> requestMicPermission()));
    }
  }

  /**
   * Set once the user has really denied the mic (the system then offers a rationale). Without it,
   * "no rationale after a denial" can't tell "Don't ask again" from a dialog dismissed with Back.
   */
  private static final String KEY_MIC_DENIED_ONCE = "dictation_mic_denied_once";

  private void requestMicPermission() {
    if (!AppLock.launchExternal(() -> mMicPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO))) {
      showDictationMessage(getString(R.string.dictation_permission_denied), null, null);
    }
  }

  private void onMicPermissionResult(boolean granted) {
    if (getView() == null) return;
    if (granted) {
      // Delivered before onResume (the permission dialog paused the fragment).
      if (isResumed()) {
        startDictation();
      } else {
        mStartDictationOnResume = true;
      }
    } else if (shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)) {
      // An ordinary denial: the system will ask again next time.
      PreferenceManager.getDefaultSharedPreferences(requireContext()).edit()
          .putBoolean(KEY_MIC_DENIED_ONCE, true).apply();
      showDictationMessage(getString(R.string.dictation_permission_denied), null, null);
    } else if (!PreferenceManager.getDefaultSharedPreferences(requireContext())
        .getBoolean(KEY_MIC_DENIED_ONCE, false)) {
      // No rationale and never denied before: the system dialog was dismissed (Back or outside),
      // which is not a refusal. The next tap asks again.
      showDictationMessage(getString(R.string.dictation_permission_denied), null, null);
    } else {
      // Denied before and now no rationale: "Don't ask again" (or denied twice), so only the
      // settings page can grant it.
      Dialogs.show(Dialogs.builder(requireContext())
          .setTitle(R.string.dictation_permission_settings_title)
          .setMessage(R.string.dictation_permission_settings_message)
          .setNegativeButton(R.string.action_cancel, null)
          .setPositiveButton(R.string.dictation_action_open_settings, (d, w) -> openAppSettings()));
    }
  }

  /** Opens this app's page in system Settings without being asked for the PIN on return. */
  private void openAppSettings() {
    Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", requireContext().getPackageName(), null));
    AppLock.launchExternal(() -> mAppSettingsLauncher.launch(intent));
  }

  private void startDictation() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || mDictation == null || !mLoaded
        || !isResumed()) {
      return;
    }
    if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.RECORD_AUDIO)
        != PackageManager.PERMISSION_GRANTED) {
      return;
    }
    mDictation.start();
  }

  /** Mic button look: idle (tonal, mic) or listening (primary, stop, pulsing). */
  private void showDictationState(boolean listening) {
    int background = MaterialColors.getColor(mDictateButton, listening
        ? androidx.appcompat.R.attr.colorPrimary
        : com.google.android.material.R.attr.colorSecondaryContainer);
    int foreground = MaterialColors.getColor(mDictateButton, listening
        ? com.google.android.material.R.attr.colorOnPrimary
        : com.google.android.material.R.attr.colorOnSecondaryContainer);
    mDictateButton.setBackgroundTintList(ColorStateList.valueOf(background));
    mDictateButton.setIconTint(ColorStateList.valueOf(foreground));
    mDictateButton.setIconResource(listening ? R.drawable.ic_stop : R.drawable.ic_mic);
    mDictateButton.setContentDescription(
        getString(listening ? R.string.dictation_stop : R.string.dictation_start));
    if (listening) {
      mDictationPartial.setText(R.string.dictation_listening);
      mDictationPartial.setVisibility(View.VISIBLE);
      startPulse();
    } else {
      mDictationPartial.setText(null);
      mDictationPartial.setVisibility(View.GONE);
      stopPulse();
    }
  }

  private void startPulse() {
    stopPulse();
    // Skipped when the user turned animations off (animator duration scale 0).
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !ValueAnimator.areAnimatorsEnabled()) return;
    mPulse = ObjectAnimator.ofFloat(mDictateButton, View.ALPHA, 1f, 0.55f);
    mPulse.setDuration(700);
    mPulse.setRepeatMode(ValueAnimator.REVERSE);
    mPulse.setRepeatCount(ValueAnimator.INFINITE);
    mPulse.start();
  }

  private void stopPulse() {
    if (mPulse != null) {
      mPulse.cancel();
      mPulse = null;
    }
    if (mDictateButton != null) mDictateButton.setAlpha(1f);
  }

  /** Inserts a final phrase at the cursor of the dictation target, keeping the cursor after it. */
  private void insertDictated(@NonNull String segment) {
    EditText field = mDictationTarget;
    Editable text = field.getText();
    DictationText.Insertion insertion = DictationText.insert(
        text, field.getSelectionStart(), field.getSelectionEnd(), segment);
    if (insertion.text.isEmpty()) return;
    text.replace(insertion.start, insertion.end, insertion.text);
    field.setSelection(Math.min(insertion.cursor, text.length()));
  }

  /** Shows a dictation message as a Snackbar, with an optional action. */
  private void showDictationMessage(@NonNull CharSequence message, @Nullable CharSequence action,
                                    @Nullable Runnable onAction) {
    View view = getView();
    if (view == null) return;
    Snackbar snackbar = NavHelper.snackbar(this, view, message,
        action == null ? Snackbar.LENGTH_LONG : 8000);
    if (action != null && onAction != null) snackbar.setAction(action, v -> onAction.run());
    // Some messages (language not downloaded) need more than Material's default two lines.
    TextView text = snackbar.getView().findViewById(com.google.android.material.R.id.snackbar_text);
    if (text != null) text.setMaxLines(5);
    snackbar.show();
  }

  @NonNull
  private static String languageName() {
    Locale locale = Locale.getDefault();
    return locale.getDisplayName(locale);
  }

  /** Last characters of the live text, so a long phrase stays on two lines. */
  @NonNull
  private static String tail(@NonNull String text) {
    final int max = 120;
    return text.length() <= max ? text : "\u2026" + text.substring(text.length() - max);
  }

  @RequiresApi(Build.VERSION_CODES.TIRAMISU)
  private final class DictationListener implements DictationController.Listener {
    @Override
    public void onListening() {
      showDictationState(true);
    }

    @Override
    public void onPartial(@NonNull String text) {
      mDictationPartial.setText(tail(text));
    }

    @Override
    public void onFinalSegment(@NonNull String text) {
      insertDictated(text);
      mDictationPartial.setText(R.string.dictation_listening);
    }

    @Override
    public void onStopped(@NonNull DictationController.StopReason reason, int errorCode) {
      showDictationState(false);
      switch (reason) {
        case DONE:
          break;
        case NO_SPEECH:
          showDictationMessage(getString(R.string.dictation_no_speech), null, null);
          break;
        case NO_PERMISSION:
          showDictationMessage(getString(R.string.dictation_permission_denied), null, null);
          break;
        case LANGUAGE_NOT_SUPPORTED:
          showDictationMessage(getString(R.string.dictation_language_not_supported, languageName()),
              null, null);
          break;
        case LANGUAGE_NOT_DOWNLOADED:
          showDictationMessage(getString(R.string.dictation_language_not_downloaded, languageName()),
              getString(R.string.dictation_action_download), () -> {
                // Not wrapped in AppLock.launchExternal: the download prompt is a dialog that only
                // pauses this Activity, so a skip would stay pending and let a later short trip out
                // pass without the PIN. If it does cover the app, the PIN is asked on return.
                if (mDictation != null) mDictation.triggerModelDownload();
              });
          break;
        case BUSY:
          showDictationMessage(getString(R.string.dictation_busy), null, null);
          break;
        case AUDIO:
          showDictationMessage(getString(R.string.dictation_audio_error), null, null);
          break;
        default:
          showDictationMessage(getString(R.string.dictation_error, errorCode), null, null);
          break;
      }
    }
  }

  /** Toolbar Save: inserts or updates, then goes back with "Entry added" / "Entry updated". */
  private void save() {
    if (!mLoaded) return;
    String title = mTitle.getText().toString();
    String body = mBody.getText().toString();
    String message;
    if (mEntryId == null) {
      if (title.trim().isEmpty() && body.trim().isEmpty()) {
        leave(null); // nothing written: nothing to save
        return;
      }
      DiaryEntry entry = new DiaryEntry();
      entry.setGroup(mFolderId);
      copyFormInto(entry, title, body);
      mViewModel.insert(entry);
      message = getString(R.string.entry_added);
    } else {
      if (mEntry == null) return; // deleted elsewhere meanwhile
      copyFormInto(mEntry, title, body);
      mViewModel.update(mEntry);
      message = getString(R.string.entry_updated);
    }
    leave(message);
  }

  private void copyFormInto(@NonNull DiaryEntry entry, @NonNull String title, @NonNull String body) {
    entry.setDesc(title);
    entry.setText(body);
    entry.setDay(mDay);
    entry.setMonth(mMonth);
    entry.setYear(mYear);
  }

  /** Back/Up with unsaved changes. */
  private void confirmDiscard() {
    hideKeyboard();
    Dialogs.show(Dialogs.destructive(requireContext())
        .setTitle(R.string.discard_title)
        .setMessage(R.string.discard_message)
        .setNegativeButton(R.string.action_keep_editing, null)
        .setPositiveButton(R.string.action_discard, (dialog, which) -> leave(null)));
  }

  /** Toolbar Delete (editing only): asks, deletes and returns to the month. */
  private void confirmDelete() {
    if (mEntry == null) return;
    DiaryEntry entry = mEntry;
    Dialogs.show(Dialogs.destructive(requireContext())
        .setTitle(R.string.delete_entry_title)
        .setMessage(R.string.delete_entry_message)
        .setNegativeButton(R.string.action_cancel, null)
        .setPositiveButton(R.string.action_delete, (dialog, which) -> {
          mViewModel.delete(entry);
          hideKeyboard();
          mDiscardCallback.setEnabled(false);
          // Skip the (now deleted) entry's view and return to the month.
          NavHelper.postMessage(this, R.id.dayFragment, getString(R.string.entry_deleted));
          NavHostFragment.findNavController(this).popBackStack(R.id.dayFragment, false);
        }));
  }

  /** Closes the editor without asking again, optionally leaving a message for the previous screen. */
  private void leave(@Nullable String message) {
    hideKeyboard();
    mDiscardCallback.setEnabled(false);
    if (message != null) NavHelper.postMessage(this, message);
    NavHostFragment.findNavController(this).popBackStack();
  }

  private void showKeyboard(@NonNull View field) {
    field.post(() -> {
      InputMethodManager imm = (InputMethodManager) field.getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
      if (imm != null) imm.showSoftInput(field, InputMethodManager.SHOW_IMPLICIT);
    });
  }

  private void hideKeyboard() {
    View view = getView();
    if (view == null) return;
    InputMethodManager imm = (InputMethodManager) view.getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
    if (imm != null) imm.hideSoftInputFromWindow(view.getWindowToken(), 0);
  }
}
