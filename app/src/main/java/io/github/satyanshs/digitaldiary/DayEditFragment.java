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
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputFilter;
import android.text.TextWatcher;
import android.text.format.DateUtils;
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
import androidx.annotation.VisibleForTesting;
import androidx.core.content.ContextCompat;
import androidx.core.view.MenuProvider;
import androidx.core.view.inputmethod.EditorInfoCompat;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.NavBackStackEntry;
import androidx.navigation.NavController;
import androidx.navigation.fragment.NavHostFragment;
import androidx.preference.PreferenceManager;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.datepicker.MaterialDatePicker;
import com.google.android.material.snackbar.Snackbar;

import java.util.Locale;
import java.util.List;
import java.util.Random;
import java.util.UUID;

/**
 * Editor for a new or existing entry: a date button, the optional mood, a single-line title and a
 * body that fills the rest of the screen (tapping anywhere below the text focuses it). The
 * toolbar has the star (favourite), Save (✓) and, when editing, Delete in the overflow.
 *
 * <p>Safe Args (nav_graph.xml): {@code entryId} = the entry to edit, or {@code null} for a new
 * one; {@code date} = the date of a new entry ({@link Days#number}, 0 = today); {@code draftKey} =
 * the unsaved new entry to continue; {@code restoreDraft} = take over a draft without asking.
 * "Write" on the home screen decides all of them with {@link WriteTarget}.
 *
 * <ul>
 *   <li><b>Date:</b> the button opens a {@link MaterialDatePicker} on the current date. A new
 *       entry has the date it was opened for. The picker works in UTC milliseconds; see
 *       {@link DateLabels#toUtcMillis}. Saving files the entry under the month of its date and
 *       creates that month if needed; until then no month is created.</li>
 *   <li><b>Tags:</b> the "Tags" chip opens {@link TagsSheet}; #words in the text count too and are
 *       listed there. The text itself is never changed.</li>
 *   <li><b>Mood and star:</b> {@link MoodPicker} (tap again to clear) and the toolbar star; both
 *       are saved with the entry.</li>
 *   <li><b>Save</b> (B2, B9): inserts or updates the row and waits for the result. Save is
 *       disabled while the write is in flight. On success the draft is deleted and the editor goes
 *       back with "Entry added" / "Entry updated" ({@link NavHelper#postMessage}). On failure it
 *       stays, keeps the text (and the draft) and shows a Snackbar with Retry. If the entry was
 *       deleted meanwhile it offers "Save as new". A new entry with no title, text, mood, star or
 *       tag is simply discarded.
 *       The result is kept in {@link EditorState} (a ViewModel), so it is not lost on rotation.</li>
 *   <li><b>Draft autosave</b> (I1): while the form differs from what was loaded, an
 *       {@link EntryDraft} is saved 1.5 s after the last change and in {@link #onStop} (Home, the
 *       re-lock screen, rotation, process kill afterwards). It is deleted after a successful save
 *       or delete, and on "Discard". When the editor opens and a draft for the same target is
 *       worth restoring ({@link DraftPolicy}), a non-cancelable dialog asks "Restore unsaved
 *       draft?" (Restore / Discard), unless the argument {@code restoreDraft} is set.</li>
 *   <li><b>Unsaved changes:</b> while the form differs from what was loaded, Back and the
 *       toolbar Up arrow (which {@link MainActivity} routes through Back) offer Save, Discard and
 *       Keep editing ({@link ConfirmDialogFragment}, survives rotation).</li>
 *   <li><b>Limits and privacy</b> (B5, I3): the title and body have length limits
 *       ({@link #MAX_TITLE_LENGTH}, {@link #MAX_TEXT_LENGTH}; an older, longer entry keeps its
 *       length). Unless turned off in Settings ({@link PrivacyPrefs#isKeyboardLearningOff()}),
 *       both fields ask the keyboard not to learn from what is typed
 *       ({@code IME_FLAG_NO_PERSONALIZED_LEARNING}); both also hide Gboard's mic key.</li>
 *   <li><b>Word count</b> under the body ({@link WordCount}), with the characters left when the
 *       body is close to its limit.</li>
 *   <li><b>Writing prompts:</b> while the body is empty, a "Need inspiration?" chip shows a
 *       random prompt ({@code R.array.writing_prompts}); "Use" puts it in the title if that is
 *       empty, otherwise at the start of the body.</li>
 *   <li><b>Loading:</b> the form is filled once, when the entry has loaded (a new one:
 *       at once); later DB emissions never overwrite what the user is typing.
 *       Until then Save is ignored and the date and mic buttons are disabled.</li>
 *   <li><b>Dictation</b> (Android 13+ with an on-device recogniser, otherwise the mic button is
 *       hidden): tap the mic to start, tap again to stop. {@link DictationController} runs the
 *       on-device recogniser; live text shows above the body and each final phrase is inserted at
 *       the cursor of the focused field (title or body; body if neither) by
 *       {@link DictationText}. The first tap explains and requests {@code RECORD_AUDIO}; when it is
 *       permanently denied, a dialog offers the app's settings page (opened under
 *       {@link AppLock#launchExternal}, so returning does not ask for the PIN). Dictation is
 *       cancelled in {@link #onPause} (navigation, rotation, background, re-lock): phrases already
 *       inserted stay, the phrase in progress is dropped.</li>
 * </ul>
 */
public class DayEditFragment extends Fragment {
  /** Longest title, in chars (B5); the same limit import enforces. */
  @VisibleForTesting
  static final int MAX_TITLE_LENGTH = DiaryEntry.MAX_TITLE_LENGTH;
  /** Longest body, in chars (B5); the same limit import enforces. */
  @VisibleForTesting
  static final int MAX_TEXT_LENGTH = DiaryEntry.MAX_TEXT_LENGTH;
  /** The word count shows the characters left once fewer than this many remain. */
  private static final int CHARS_LEFT_WARNING = 2_000;

  /** Autosave delay after the last change. */
  private static final long AUTOSAVE_DELAY_MS = 1500;
  /** Word count refresh delay (the body can be long). */
  private static final long WORD_COUNT_DELAY_MS = 250;

  private static final String STATE_DAY = "day", STATE_MONTH = "month", STATE_YEAR = "year";
  private static final String STATE_LOADED = "loaded";
  private static final String STATE_INITIAL_TITLE = "initialTitle", STATE_INITIAL_BODY = "initialBody";
  private static final String STATE_INITIAL_DATE = "initialDate";
  private static final String STATE_MOOD = "mood", STATE_INITIAL_MOOD = "initialMood";
  private static final String STATE_FAVORITE = "favorite", STATE_INITIAL_FAVORITE = "initialFavorite";
  private static final String STATE_DRAFT_CHECKED = "draftChecked";
  private static final String STATE_AUTO_RESTORE = "autoRestore";
  private static final String STATE_TITLE_LIMIT = "titleLimit", STATE_BODY_LIMIT = "bodyLimit";
  private static final String STATE_PROMPT = "prompt";
  private static final String TAG_DATE_PICKER = "datePicker";

  private static final String REQUEST_RESTORE_DRAFT = "editor_restore_draft";
  private static final String REQUEST_DISCARD = "editor_discard";
  private static final String REQUEST_DELETE = "editor_delete";
  private static final String REQUEST_ENTRY_GONE = "editor_entry_gone";
  private static final String STATE_TAGS = "tags", STATE_INITIAL_TAGS = "initialTags";
  private static final String STATE_DRAFT_KEY = "draftKey";
  private static final String TAG_TAGS_SHEET = "tagsSheet";

  private AppViewModel mViewModel;
  /** Save state that must survive rotation (a write in flight, its result). */
  private EditorState mState;
  /** Entry being edited; null for a new entry. */
  @Nullable
  private UUID mEntryId;
  /** Date argument for a new entry ({@link Days#number}), 0 = today. */
  private int mDateArg;
  /** {@link EntryDraft#key} of a new entry; unused for an existing one. */
  private String mDraftKey;
  /** Latest copy of the entry being edited; null for a new entry, until loaded, or if deleted. */
  @Nullable
  private DiaryEntry mEntry;
  /** True once the entry's LiveData has emitted (so a null {@link #mEntry} means "deleted"). */
  private boolean mEntryLoaded;

  /** Selected date (month 0-based). */
  private int mDay, mMonth, mYear;
  /** Mood 1-5 or null, and the star. */
  @Nullable
  private Integer mMood;
  private boolean mFavorite;
  /** Added tags in their stored form ({@link Tags#encode}). */
  private String mTags = "";
  /** True once the form holds its starting values (loaded from the DB or restored). */
  private boolean mLoaded;
  /** What the form started with, to detect unsaved changes. */
  private String mInitialTitle = "", mInitialBody = "";
  private long mInitialDate;
  @Nullable
  private Integer mInitialMood;
  private boolean mInitialFavorite;
  private String mInitialTags = "";
  /** Set by "New entry for today": what to open after the save that is under way. */
  private boolean mOpenNewAfterSave;
  /**
   * True once a stored draft has been dealt with (none, restored, or discarded). Autosave waits
   * for it, so a fresh form never overwrites an older draft before the user has chosen.
   */
  private boolean mDraftChecked;
  /** True while a draft lookup is running. */
  private boolean mDraftCheckRunning;
  /** Restore the draft without asking (the user chose "Continue" on the month's draft card). */
  private boolean mAutoRestore;
  /** Length limits of the fields: the maximum, or a longer loaded text's length. */
  private int mTitleLimit = MAX_TITLE_LENGTH, mBodyLimit = MAX_TEXT_LENGTH;
  /** Index of the shown writing prompt, or -1 if the prompt card is hidden. */
  private int mPromptIndex = -1;
  /** Set when the editor is leaving: no more autosaves. */
  private boolean mClosing;

  private final Handler mHandler = new Handler(Looper.getMainLooper());
  private final Runnable mAutosave = this::autosaveNow;
  private final Runnable mWordCountUpdate = this::updateWordCount;
  private final Random mRandom = new Random();
  /** R.array.writing_prompts, read once per view. */
  private String[] mPrompts = new String[0];

  private EditText mTitle, mBody;
  private MaterialButton mDateButton;
  private MoodPicker mMoodPicker;
  private TextView mWordCount;
  private Chip mPromptChip;
  private Chip mTagsChip;
  private View mPromptCard;
  private TextView mPromptText;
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
  /**
   * Enabled while there are unsaved changes (Back then asks "Discard changes?") or a save is in
   * flight (Back is ignored until it finishes).
   */
  private final OnBackPressedCallback mDiscardCallback = new OnBackPressedCallback(false) {
    @Override
    public void handleOnBackPressed() {
      if (mState.saving) return;
      confirmDiscard();
    }
  };

  @Override
  public void onCreate(@Nullable Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);
    mViewModel = new ViewModelProvider(this).get(AppViewModel.class);
    mState = new ViewModelProvider(this).get(EditorState.class);
    DayEditFragmentArgs args = DayEditFragmentArgs.fromBundle(requireArguments());
    mEntryId = args.getEntryId();
    mDateArg = args.getDate();
    mDraftKey = args.getDraftKey();
    if (mDraftKey == null) mDraftKey = EntryDraft.newKey();
    if (savedInstanceState != null) {
      mDay = savedInstanceState.getInt(STATE_DAY);
      mMonth = savedInstanceState.getInt(STATE_MONTH);
      mYear = savedInstanceState.getInt(STATE_YEAR);
      mLoaded = savedInstanceState.getBoolean(STATE_LOADED);
      mInitialTitle = savedInstanceState.getString(STATE_INITIAL_TITLE, "");
      mInitialBody = savedInstanceState.getString(STATE_INITIAL_BODY, "");
      mInitialDate = savedInstanceState.getLong(STATE_INITIAL_DATE);
      mMood = moodFrom(savedInstanceState, STATE_MOOD);
      mInitialMood = moodFrom(savedInstanceState, STATE_INITIAL_MOOD);
      mFavorite = savedInstanceState.getBoolean(STATE_FAVORITE);
      mInitialFavorite = savedInstanceState.getBoolean(STATE_INITIAL_FAVORITE);
      mDraftChecked = savedInstanceState.getBoolean(STATE_DRAFT_CHECKED);
      mAutoRestore = savedInstanceState.getBoolean(STATE_AUTO_RESTORE);
      mTitleLimit = savedInstanceState.getInt(STATE_TITLE_LIMIT, MAX_TITLE_LENGTH);
      mBodyLimit = savedInstanceState.getInt(STATE_BODY_LIMIT, MAX_TEXT_LENGTH);
      mPromptIndex = savedInstanceState.getInt(STATE_PROMPT, -1);
      mTags = savedInstanceState.getString(STATE_TAGS, "");
      mInitialTags = savedInstanceState.getString(STATE_INITIAL_TAGS, "");
      mDraftKey = savedInstanceState.getString(STATE_DRAFT_KEY, mDraftKey);
    } else {
      mAutoRestore = args.getRestoreDraft();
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
    registerDialogResults();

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
  private static Integer moodFrom(@NonNull Bundle state, @NonNull String key) {
    int mood = state.getInt(key, 0);
    return DiaryEntry.isValidMood(mood) ? mood : null;
  }

  /** Answers of the rotation-safe confirmation dialogs. */
  private void registerDialogResults() {
    FragmentManager fm = getChildFragmentManager();
    fm.setFragmentResultListener(REQUEST_RESTORE_DRAFT, this, (key, result) -> {
      if (ConfirmDialogFragment.isConfirmed(result)) {
        restoreDraft();
      } else {
        mViewModel.clearDraft(mEntryId, mDraftKey);
        mDraftChecked = true;
        if (getView() != null && mEntryId == null) {
          mTitle.requestFocus();
          showKeyboard(mTitle);
        }
      }
    });
    fm.setFragmentResultListener(REQUEST_DISCARD, this, (key, result) -> {
      if (ConfirmDialogFragment.isConfirmed(result)) {
        save();
      } else if (ConfirmDialogFragment.isNeutral(result)) {
        discardAndLeave();
      }
    });
    fm.setFragmentResultListener(REQUEST_DELETE, this, (key, result) -> {
      if (ConfirmDialogFragment.isConfirmed(result)) deleteEntry();
    });
    fm.setFragmentResultListener(REQUEST_ENTRY_GONE, this, (key, result) -> {
      if (ConfirmDialogFragment.isConfirmed(result)) {
        saveAsNew();
      } else {
        discardAndLeave();
      }
    });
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
    mClosing = false;

    mTitle = view.findViewById(R.id.edit_entry_title);
    mBody = view.findViewById(R.id.edit_entry_body);
    mDateButton = view.findViewById(R.id.button_entry_date);
    mDateButton.setOnClickListener(v -> showDatePicker());
    mMoodPicker = view.findViewById(R.id.mood_picker);
    mWordCount = view.findViewById(R.id.text_word_count);
    mTagsChip = view.findViewById(R.id.chip_tags);
    mTagsChip.setOnClickListener(v -> showTagsSheet());
    setUpPrompts(view);
    applyFieldLimits();
    applyKeyboardPrivacy();

    mMoodPicker.setMood(mMood);
    mMoodPicker.setOnMoodChangedListener(mood -> {
      mMood = mood;
      onFormChanged();
    });

    TextWatcher watcher = new TextWatcher() {
      @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
      @Override public void onTextChanged(CharSequence s, int start, int count, int after) {}
      @Override public void afterTextChanged(Editable s) { onFormChanged(); }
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
      mMoodPicker.setEnabled(false);
    }
    if (isNew && !mLoaded) {
      int date = mDateArg == 0 ? Days.today() : mDateArg;
      fillForm("", "", Days.year(date), Days.month(date), Days.day(date), null, false, "");
      // The keyboard opens once the draft check is done (not behind "Restore unsaved draft?").
      mTitle.requestFocus();
    }
    if (!isNew) {
      mViewModel.getEntry(mEntryId).observe(getViewLifecycleOwner(), entry -> {
        mEntry = entry;
        mEntryLoaded = true;
        if (entry != null && !mLoaded) {
          fillForm(entry.getText(), entry.getDesc(), entry.getYear(), entry.getMonth(),
              entry.getDay(), entry.getMood(), entry.isFavorite(), entry.getTags());
        }
        maybeCheckDraft();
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
        menu.findItem(R.id.action_delete_entry).setEnabled(!mState.saving);
        menu.findItem(R.id.action_save_entry).setEnabled(!mState.saving);
        menu.findItem(R.id.action_new_entry_today).setVisible(mEntryId != null);
        menu.findItem(R.id.action_new_entry_today).setEnabled(mLoaded && !mState.saving);
        MenuItem star = menu.findItem(R.id.action_toggle_favorite);
        star.setIcon(mFavorite ? R.drawable.ic_star : R.drawable.ic_star_border);
        star.setTitle(mFavorite ? R.string.action_favorite_remove : R.string.action_favorite_add);
        star.setEnabled(mLoaded && !mState.saving);
      }

      @Override
      public boolean onMenuItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == R.id.action_save_entry) {
          save();
          return true;
        } else if (item.getItemId() == R.id.action_delete_entry) {
          confirmDelete();
          return true;
        } else if (item.getItemId() == R.id.action_new_entry_today) {
          newEntryForToday();
          return true;
        } else if (item.getItemId() == R.id.action_toggle_favorite) {
          if (mLoaded && !mState.saving) {
            mFavorite = !mFavorite;
            requireActivity().invalidateMenu();
            onFormChanged();
          }
          return true;
        }
        return false;
      }
    }, getViewLifecycleOwner(), Lifecycle.State.RESUMED);

    // Result of a save that finished while this view was gone (rotation) or is still to come.
    mState.outcome.observe(getViewLifecycleOwner(), this::onSaveOutcome);
    updateDiscardCallback();
    updateWordCount();
    updatePromptViews();
    maybeCheckDraft();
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
  public void onStop() {
    super.onStop();
    // Home, the re-lock screen, rotation: keep what was typed (I1). The process may be killed
    // from here on.
    mHandler.removeCallbacks(mAutosave);
    autosaveNow();
  }

  @Override
  public void onDestroyView() {
    super.onDestroyView();
    mHandler.removeCallbacks(mAutosave);
    mHandler.removeCallbacks(mWordCountUpdate);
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
    outState.putInt(STATE_MOOD, mMood == null ? 0 : mMood);
    outState.putInt(STATE_INITIAL_MOOD, mInitialMood == null ? 0 : mInitialMood);
    outState.putBoolean(STATE_FAVORITE, mFavorite);
    outState.putBoolean(STATE_INITIAL_FAVORITE, mInitialFavorite);
    outState.putBoolean(STATE_DRAFT_CHECKED, mDraftChecked);
    outState.putBoolean(STATE_AUTO_RESTORE, mAutoRestore);
    outState.putInt(STATE_TITLE_LIMIT, mTitleLimit);
    outState.putInt(STATE_BODY_LIMIT, mBodyLimit);
    outState.putInt(STATE_PROMPT, mPromptIndex);
    outState.putString(STATE_TAGS, mTags);
    outState.putString(STATE_INITIAL_TAGS, mInitialTags);
    outState.putString(STATE_DRAFT_KEY, mDraftKey);
  }

  // ===== Form =====

  /** Puts the starting values into the form and remembers them for change detection. */
  private void fillForm(@Nullable String body, @Nullable String title, int year, int month, int day,
                        @Nullable Integer mood, boolean favorite, @NonNull String tags) {
    mInitialTitle = title == null ? "" : title;
    mInitialBody = body == null ? "" : body;
    mYear = year;
    mMonth = month;
    mDay = day;
    mInitialDate = DateLabels.toUtcMillis(year, month, day);
    mMood = mood;
    mInitialMood = mood;
    mFavorite = favorite;
    mInitialFavorite = favorite;
    mTags = tags;
    mInitialTags = tags;
    setFieldText(mInitialTitle, mInitialBody);
    mMoodPicker.setMood(mood);
    mLoaded = true;
    showDate();
    requireActivity().invalidateMenu();
    updateDiscardCallback();
    updatePromptViews();
    maybeCheckDraft();
  }

  /**
   * Sets both fields, first widening their length limits if a stored text is longer than the
   * limit (an entry from before v5), so nothing is cut off.
   */
  private void setFieldText(@NonNull String title, @NonNull String body) {
    mTitleLimit = Math.max(mTitleLimit, title.length());
    mBodyLimit = Math.max(mBodyLimit, body.length());
    applyFieldLimits();
    mTitle.setText(title);
    mBody.setText(body);
  }

  private void applyFieldLimits() {
    mTitle.setFilters(new InputFilter[]{new InputFilter.LengthFilter(mTitleLimit)});
    mBody.setFilters(new InputFilter[]{new InputFilter.LengthFilter(mBodyLimit)});
  }

  /** Asks the keyboard not to learn from the diary (I3), unless turned off in Settings. */
  private void applyKeyboardPrivacy() {
    if (!PrivacyPrefs.get(requireContext()).isKeyboardLearningOff()) return;
    for (EditText field : new EditText[]{mTitle, mBody}) {
      field.setImeOptions(field.getImeOptions() | EditorInfoCompat.IME_FLAG_NO_PERSONALIZED_LEARNING);
    }
  }

  /** Shows the selected date on the button ("Sun, 20 Dec 2026") and enables the controls. */
  private void showDate() {
    String label = DateLabels.mediumDate(mYear, mMonth, mDay, Locale.getDefault());
    mDateButton.setText(label);
    mDateButton.setContentDescription(getString(R.string.entry_date_description, label));
    mDateButton.setEnabled(true);
    mDictateButton.setEnabled(true);
    mMoodPicker.setEnabled(true);
  }

  /** @return true if the title, body, date, mood or star differ from what the form started with. */
  private boolean hasUnsavedChanges() {
    return mLoaded && (!mTitle.getText().toString().equals(mInitialTitle)
        || !mBody.getText().toString().equals(mInitialBody)
        || DateLabels.toUtcMillis(mYear, mMonth, mDay) != mInitialDate
        || !(mMood == null ? mInitialMood == null : mMood.equals(mInitialMood))
        || mFavorite != mInitialFavorite || !mTags.equals(mInitialTags));
  }

  private void updateDiscardCallback() {
    mDiscardCallback.setEnabled(mState.saving || hasUnsavedChanges());
  }

  /** Any edit: Back protection, word count, prompt chip and the debounced autosave. */
  private void onFormChanged() {
    updateDiscardCallback();
    mHandler.removeCallbacks(mWordCountUpdate);
    mHandler.postDelayed(mWordCountUpdate, WORD_COUNT_DELAY_MS);
    updatePromptViews();
    scheduleAutosave();
  }

  /** "120 words", plus "312 characters left" near the limit. */
  private void updateWordCount() {
    if (mWordCount == null || getView() == null) return;
    showTagCount();
    Editable body = mBody.getText();
    int words = WordCount.count(body);
    String count = getResources().getQuantityString(R.plurals.word_count, words,
        String.format(Locale.getDefault(), "%,d", words));
    int left = Math.max(0, MAX_TEXT_LENGTH - body.length());
    if (left < CHARS_LEFT_WARNING) {
      String leftText = left == 0 ? getString(R.string.length_limit_reached)
          : getResources().getQuantityString(R.plurals.characters_left, left,
              String.format(Locale.getDefault(), "%,d", left));
      mWordCount.setText(getString(R.string.entry_meta_separator, count, leftText));
      mWordCount.setTextColor(MaterialColors.getColor(mWordCount,
          left == 0 ? androidx.appcompat.R.attr.colorError
              : com.google.android.material.R.attr.colorOnSurfaceVariant));
    } else {
      mWordCount.setText(count);
      mWordCount.setTextColor(MaterialColors.getColor(mWordCount,
          com.google.android.material.R.attr.colorOnSurfaceVariant));
    }
    mWordCount.setVisibility(words == 0 && left >= CHARS_LEFT_WARNING ? View.INVISIBLE : View.VISIBLE);
  }

  // ===== Tags =====

  /** The added tags in their stored form; {@link TagsSheet} shows and changes them. */
  @NonNull
  String getTags() {
    return mTags;
  }

  /** The #words of the text as it is now, which count as tags too. */
  @NonNull
  List<String> getHashtags() {
    return Tags.of("", mTitle.getText().toString(), mBody.getText().toString());
  }

  /** Called by {@link TagsSheet} on every change. */
  void setTags(@NonNull String tags) {
    if (tags.equals(mTags)) return;
    mTags = tags;
    showTagCount();
    onFormChanged();
  }

  private void showTagsSheet() {
    FragmentManager fm = getChildFragmentManager();
    if (!mLoaded || mState.saving || fm.isStateSaved() || fm.findFragmentByTag(TAG_TAGS_SHEET) != null) {
      return;
    }
    hideKeyboard();
    new TagsSheet().show(fm, TAG_TAGS_SHEET);
  }

  private void showTagCount() {
    int count = Tags.of(mTags, mTitle.getText().toString(), mBody.getText().toString()).size();
    mTagsChip.setText(count == 0 ? getString(R.string.tags_chip)
        : getString(R.string.tags_chip_count, count));
    mTagsChip.setContentDescription(count == 0 ? getString(R.string.tags_chip)
        : getResources().getQuantityString(R.plurals.tags_chip_description, count, count));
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
      onFormChanged();
    });
  }

  // ===== Writing prompts =====

  private void setUpPrompts(@NonNull View view) {
    mPromptChip = view.findViewById(R.id.chip_prompt);
    mPromptCard = view.findViewById(R.id.card_prompt);
    mPromptText = view.findViewById(R.id.text_prompt);
    mPrompts = getResources().getStringArray(R.array.writing_prompts);
    mPromptChip.setOnClickListener(v -> showPrompt(randomPromptIndex()));
    view.findViewById(R.id.button_prompt_another).setOnClickListener(v -> showPrompt(randomPromptIndex()));
    view.findViewById(R.id.button_prompt_close).setOnClickListener(v -> showPrompt(-1));
    view.findViewById(R.id.button_prompt_use).setOnClickListener(v -> usePrompt());
  }

  /** A random prompt, different from the one shown. */
  private int randomPromptIndex() {
    int count = mPrompts.length;
    if (count <= 1) return 0;
    int index;
    do {
      index = mRandom.nextInt(count);
    } while (index == mPromptIndex);
    return index;
  }

  private void showPrompt(int index) {
    mPromptIndex = index;
    updatePromptViews();
    if (index >= 0) mPromptText.announceForAccessibility(mPromptText.getText());
  }

  /** Card while a prompt is chosen and the body is empty; otherwise the chip if the body is empty. */
  private void updatePromptViews() {
    if (mPromptChip == null) return;
    boolean bodyEmpty = mBody.getText().toString().trim().isEmpty();
    if (!bodyEmpty) mPromptIndex = -1;
    boolean showCard = mLoaded && mPromptIndex >= 0 && mPromptIndex < mPrompts.length;
    if (showCard) mPromptText.setText(mPrompts[mPromptIndex]);
    mPromptCard.setVisibility(showCard ? View.VISIBLE : View.GONE);
    mPromptChip.setVisibility(mLoaded && bodyEmpty && !showCard ? View.VISIBLE : View.GONE);
  }

  /** Puts the prompt into the empty title, or else at the start of the body. */
  private void usePrompt() {
    if (mPromptIndex < 0) return;
    String prompt = mPromptText.getText().toString();
    mPromptIndex = -1;
    if (mTitle.getText().toString().trim().isEmpty()) {
      mTitle.setText(prompt);
    } else {
      mBody.getText().insert(0, prompt + "\n");
    }
    mBody.requestFocus();
    mBody.setSelection(mBody.getText().length());
    showKeyboard(mBody);
    updatePromptViews();
  }

  // ===== Drafts =====

  private void scheduleAutosave() {
    mHandler.removeCallbacks(mAutosave);
    if (!mLoaded || !mDraftChecked || mClosing) return;
    mHandler.postDelayed(mAutosave, AUTOSAVE_DELAY_MS);
  }

  /**
   * Saves the form as a draft if it has unsaved changes, else deletes any draft. Not while a save
   * is running: a draft written after it would offer the saved entry once more.
   */
  private void autosaveNow() {
    if (!mLoaded || !mDraftChecked || mClosing || mState.saving || mTitle == null) return;
    if (hasUnsavedChanges()) {
      mViewModel.saveDraft(buildDraft());
    } else {
      mViewModel.clearDraft(mEntryId, mDraftKey);
    }
  }

  @NonNull
  private EntryDraft buildDraft() {
    EntryDraft draft = mEntryId == null ? EntryDraft.forNew(mDraftKey)
        : EntryDraft.forEntry(mEntryId, mEntry == null || mEntry.getGroup() == null
            ? DiaryEntry.FOLDER_GROUP : mEntry.getGroup());
    draft.title = mTitle.getText().toString();
    draft.text = mBody.getText().toString();
    draft.year = mYear;
    draft.month = mMonth;
    draft.day = mDay;
    draft.mood = mMood;
    draft.favorite = mFavorite;
    draft.tags = mTags;
    return draft;
  }

  /**
   * Once the form is filled (and, when editing, the entry is known), looks for a stored draft of
   * this entry (or of a new entry in this month) and offers it back.
   */
  private void maybeCheckDraft() {
    if (!mLoaded || mDraftChecked || mDraftCheckRunning || getView() == null) return;
    if (mEntryId != null && !mEntryLoaded) return;
    if (getChildFragmentManager().findFragmentByTag(REQUEST_RESTORE_DRAFT) != null) return;
    mDraftCheckRunning = true;
    mViewModel.getDraft(mEntryId, mDraftKey, new DiaryRepository.ResultCallback<EntryDraft>() {
      @Override
      public void onSuccess(@Nullable EntryDraft draft) {
        mDraftCheckRunning = false;
        if (getView() == null || mDraftChecked) return;
        boolean offer = mEntryId == null
            ? DraftPolicy.hasContent(draft)
            : mEntry != null && DraftPolicy.shouldOfferForEntry(draft, mEntry);
        if (!offer || draft == null) {
          mDraftChecked = true;
          if (draft != null) mViewModel.clearDraft(mEntryId, mDraftKey); // stale
          if (mEntryId == null) showKeyboard(mTitle);
          return;
        }
        if (mAutoRestore) {
          applyDraft(draft);
        } else {
          offerDraft(draft);
        }
      }

      @Override
      public void onError(@NonNull Exception e) {
        mDraftCheckRunning = false;
        mDraftChecked = true; // nothing to offer; autosave may start
        if (getView() != null && mEntryId == null) showKeyboard(mTitle);
      }
    });
  }

  /** "Restore unsaved draft?" (Restore / Discard; Back does not dismiss it). */
  private void offerDraft(@NonNull EntryDraft draft) {
    String when = DateUtils.formatDateTime(requireContext(), draft.updatedAt,
        DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_SHOW_TIME | DateUtils.FORMAT_ABBREV_MONTH);
    hideKeyboard();
    ConfirmDialogFragment dialog = ConfirmDialogFragment.builder(REQUEST_RESTORE_DRAFT)
        .title(R.string.draft_restore_title)
        .message(getString(mEntryId == null ? R.string.draft_restore_message_new
            : R.string.draft_restore_message_edit, when))
        .positiveButton(R.string.action_restore)
        .negativeButton(R.string.action_discard)
        .build();
    dialog.setCancelable(false);
    FragmentManager fm = getChildFragmentManager();
    if (!fm.isStateSaved() && fm.findFragmentByTag(REQUEST_RESTORE_DRAFT) == null) {
      dialog.show(fm, REQUEST_RESTORE_DRAFT);
    }
  }

  /** "Restore": reads the draft again (the dialog may have outlived the first read) and applies it. */
  private void restoreDraft() {
    mViewModel.getDraft(mEntryId, mDraftKey, new DiaryRepository.ResultCallback<EntryDraft>() {
      @Override
      public void onSuccess(@Nullable EntryDraft draft) {
        if (getView() == null) return;
        if (draft != null) {
          applyDraft(draft);
        } else {
          mDraftChecked = true;
        }
      }

      @Override
      public void onError(@NonNull Exception e) {
        mDraftChecked = true;
      }
    });
  }

  /**
   * Puts the draft into the form. The starting values stay those of the saved entry (or the empty
   * new entry), so the form counts as changed: Back asks, Save writes it.
   */
  private void applyDraft(@NonNull EntryDraft draft) {
    String title = draft.title == null ? "" : draft.title;
    String body = draft.text == null ? "" : draft.text;
    setFieldText(title, body);
    mYear = draft.year;
    mMonth = draft.month;
    mDay = draft.day;
    mMood = draft.mood != null && DiaryEntry.isValidMood(draft.mood) ? draft.mood : null;
    mFavorite = draft.favorite;
    mTags = draft.tags;
    mMoodPicker.setMood(mMood);
    mDraftChecked = true;
    mAutoRestore = false;
    showDate();
    requireActivity().invalidateMenu();
    mBody.requestFocus();
    mBody.setSelection(mBody.getText().length());
    showKeyboard(mBody);
    onFormChanged();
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

  // ===== Save, discard, delete =====

  /** Toolbar Save: inserts or updates, waits for the result (see {@link #onSaveOutcome}). */
  @VisibleForTesting
  void save() {
    if (!mLoaded || mState.saving) return;
    if (mEntryId != null && !mEntryLoaded) return;
    String title = mTitle.getText().toString();
    String body = mBody.getText().toString();
    if (mEntryId == null) {
      if (title.trim().isEmpty() && body.trim().isEmpty() && mMood == null && !mFavorite
          && mTags.isEmpty()) {
        discardAndLeave(); // nothing written: nothing to save
        return;
      }
      DiaryEntry entry = new DiaryEntry();
      copyFormInto(entry, title, body);
      insert(entry, null);
    } else {
      if (mEntry == null) { // deleted elsewhere meanwhile (B9)
        showEntryGone();
        return;
      }
      DiaryEntry entry = mEntry;
      copyFormInto(entry, title, body);
      startSaving();
      EditorState state = mState;
      mViewModel.saveChangedEntry(entry, new DiaryRepository.ResultCallback<Boolean>() {
        @Override
        public void onSuccess(@Nullable Boolean updated) {
          if (updated != null && updated) {
            state.finish(EditorState.SAVED_UPDATE);
          } else {
            state.finish(EditorState.ENTRY_GONE);
          }
        }

        @Override
        public void onError(@NonNull Exception e) {
          state.finish(EditorState.FAILED);
        }
      });
    }
  }

  /**
   * Inserts {@code entry} as a new entry; on success deletes the new-entry draft (and the draft of
   * {@code replacedEntryId}, the deleted entry it replaces after "Save as new").
   */
  private void insert(@NonNull DiaryEntry entry, @Nullable UUID replacedEntryId) {
    startSaving();
    AppViewModel viewModel = mViewModel;
    EditorState state = mState;
    mViewModel.saveNewEntry(entry, mDraftKey, new DiaryRepository.ResultCallback<DiaryEntry>() {
      @Override
      public void onSuccess(@Nullable DiaryEntry inserted) {
        if (replacedEntryId != null) viewModel.clearDraft(replacedEntryId, null);
        state.finish(EditorState.SAVED_NEW);
      }

      @Override
      public void onError(@NonNull Exception e) {
        state.finish(EditorState.FAILED);
      }
    });
  }

  /** "Save as new" after the entry was deleted while editing. */
  private void saveAsNew() {
    if (!mLoaded || mState.saving) return;
    DiaryEntry entry = new DiaryEntry();
    copyFormInto(entry, mTitle.getText().toString(), mBody.getText().toString());
    insert(entry, mEntryId);
  }

  /** "New entry for today": saves what was changed here, then opens an empty editor instead. */
  private void newEntryForToday() {
    if (!mLoaded || mState.saving) return;
    if (hasUnsavedChanges()) {
      mOpenNewAfterSave = true;
      save();
    } else {
      openNewEntryForToday();
    }
  }

  private void openNewEntryForToday() {
    mOpenNewAfterSave = false;
    mClosing = true;
    mHandler.removeCallbacks(mAutosave);
    mDiscardCallback.setEnabled(false);
    NavHelper.navigate(this, DayEditFragmentDirections.newEntryAction());
  }

  private void startSaving() {
    // Written before the save, which then deletes it: if the save fails, the text is still there.
    autosaveNow();
    mState.saving = true;
    mHandler.removeCallbacks(mAutosave);
    hideKeyboard();
    requireActivity().invalidateMenu();
    updateDiscardCallback();
  }

  /** Handles the result of a save (also one that finished during a rotation). */
  private void onSaveOutcome(@Nullable Integer outcome) {
    if (outcome == null || outcome == EditorState.NONE) return;
    mState.outcome.setValue(EditorState.NONE);
    requireActivity().invalidateMenu();
    updateDiscardCallback();
    switch (outcome) {
      case EditorState.SAVED_NEW:
        leave(getString(R.string.entry_added));
        break;
      case EditorState.SAVED_UPDATE:
        leave(getString(R.string.entry_updated));
        break;
      case EditorState.ENTRY_GONE:
        mOpenNewAfterSave = false;
        showEntryGone();
        break;
      case EditorState.FAILED:
      default:
        // Keep everything; make sure the text is in a draft too.
        mOpenNewAfterSave = false;
        autosaveNow();
        View view = getView();
        if (view != null) {
          NavHelper.snackbar(this, view, getString(R.string.save_failed), Snackbar.LENGTH_LONG)
              .setAction(R.string.action_retry, v -> save())
              .show();
        }
        break;
    }
  }

  /** B9: the entry was deleted while editing: "Save as new" or "Discard". */
  private void showEntryGone() {
    hideKeyboard();
    ConfirmDialogFragment dialog = ConfirmDialogFragment.builder(REQUEST_ENTRY_GONE)
        .title(R.string.save_entry_gone_title)
        .message(R.string.save_entry_gone_message)
        .positiveButton(R.string.action_save_as_new)
        .negativeButton(R.string.action_discard)
        .build();
    dialog.setCancelable(false);
    FragmentManager fm = getChildFragmentManager();
    if (!fm.isStateSaved() && fm.findFragmentByTag(REQUEST_ENTRY_GONE) == null) {
      dialog.show(fm, REQUEST_ENTRY_GONE);
    }
  }

  private void copyFormInto(@NonNull DiaryEntry entry, @NonNull String title, @NonNull String body) {
    entry.setDesc(title);
    entry.setText(body);
    entry.setDay(mDay);
    entry.setMonth(mMonth);
    entry.setYear(mYear);
    entry.setMood(mMood);
    entry.setFavorite(mFavorite);
    entry.setTags(mTags);
  }

  /** Back/Up with unsaved changes. */
  private void confirmDiscard() {
    hideKeyboard();
    ConfirmDialogFragment.builder(REQUEST_DISCARD)
        .title(R.string.leave_editor_title)
        .positiveButton(R.string.action_save)
        .neutralButton(R.string.action_discard)
        .negativeButton(R.string.action_keep_editing)
        .show(getChildFragmentManager(), REQUEST_DISCARD);
  }

  /** Deletes the draft and closes the editor. */
  private void discardAndLeave() {
    mViewModel.clearDraft(mEntryId, mDraftKey);
    leave(null);
  }

  /** Toolbar Delete (editing only): asks first. */
  private void confirmDelete() {
    if (mEntry == null || mState.saving) return;
    hideKeyboard();
    ConfirmDialogFragment.builder(REQUEST_DELETE)
        .title(R.string.delete_entry_title)
        .message(R.string.delete_entry_message)
        .positiveButton(R.string.action_delete)
        .destructive(true)
        .show(getChildFragmentManager(), REQUEST_DELETE);
  }

  /** Moves the entry to the trash; the screen before (not its entry view) offers Undo. */
  private void deleteEntry() {
    DiaryEntry entry = mEntry;
    if (entry == null) { // already gone
      discardAndLeave();
      return;
    }
    mViewModel.delete(entry, new DiaryRepository.ResultCallback<Boolean>() {
      @Override
      public void onSuccess(@Nullable Boolean deleted) {
        if (!isAdded() || getView() == null) return;
        mClosing = true;
        hideKeyboard();
        mDiscardCallback.setEnabled(false);
        NavController nav = NavHostFragment.findNavController(DayEditFragment.this);
        FragmentManager screens = getParentFragmentManager();
        NavBackStackEntry below = nav.getPreviousBackStackEntry();
        boolean fromReader = below != null
            && below.getDestination().getId() == R.id.dayViewFragment;
        // The deleted entry's view closes too.
        if (!fromReader || !nav.popBackStack(R.id.dayViewFragment, true)) nav.popBackStack();
        NavHelper.showEntryDeleted(screens, mViewModel, entry.getId());
      }

      @Override
      public void onError(@NonNull Exception e) {
        View view = getView();
        if (view != null) {
          NavHelper.snackbar(DayEditFragment.this, view, getString(R.string.entry_delete_failed),
              Snackbar.LENGTH_LONG).show();
        }
      }
    });
  }

  /** Closes the editor without asking again, optionally leaving a message for the previous screen. */
  private void leave(@Nullable String message) {
    if (mOpenNewAfterSave) {
      openNewEntryForToday();
      return;
    }
    mClosing = true;
    mHandler.removeCallbacks(mAutosave);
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

  /**
   * Editor state that survives rotation: whether a save is in flight and its result, delivered
   * once to whichever view is current.
   */
  public static class EditorState extends ViewModel {
    static final int NONE = 0, SAVED_NEW = 1, SAVED_UPDATE = 2, ENTRY_GONE = 3, FAILED = 4;

    /** True while an insert/update is running. */
    boolean saving;
    /** The last result ({@link #NONE} once handled). */
    final MutableLiveData<Integer> outcome = new MutableLiveData<>(NONE);

    /** Called on the main thread by the repository callbacks. */
    void finish(int result) {
      saving = false;
      outcome.setValue(result);
    }
  }
}
