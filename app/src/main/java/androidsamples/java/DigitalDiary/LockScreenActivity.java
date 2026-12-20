package androidsamples.java.DigitalDiary;

import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.widget.Button;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;

/**
 * PIN pad (buttons 1-6 plus a check button) that must be passed before the diary
 * ({@link MainActivity}) is shown. It runs in one of two modes:
 * <ul>
 *   <li><b>Launch mode</b> (default): this is the launcher Activity. On success it starts
 *       {@link MainActivity} in a fresh task (so Back does not return here).</li>
 *   <li><b>Relock mode</b> ({@link #EXTRA_RELOCK} = true, see {@link #newRelockIntent}):
 *       started by {@link MainActivity#onStart()} on top of the diary when {@link AppLock} says
 *       the app is locked (it came back from the background, or the process was recreated). On
 *       success it just finishes, returning the user to the screen they were on. Back sends the
 *       whole task to the background instead of revealing the diary.</li>
 * </ul>
 *
 * <p>Each digit button appends to {@link #str}; the check button compares it with
 * {@link #PASSWORD}. On success it calls {@link AppLock#markUnlocked()}. On failure it clears the
 * input, and after 3 wrong attempts it closes the task ({@code finishAffinity()}, which also
 * closes a {@link MainActivity} underneath in relock mode).
 *
 * <p>Nothing is persisted: no SharedPreferences, and the attempt counter resets whenever the
 * Activity is recreated.
 */
// NOTE (security): this is still a UI gate, not strong protection:
//  - the PIN is hard-coded in source/APK (anyone can read it from the APK) and cannot be changed
//    by the user. Consider a user-set PIN stored as a salted hash (or BiometricPrompt / device
//    credential);
//  - the 3-attempt limit only closes the app, so it does not slow down guessing;
//  - the diary DB itself is unencrypted and android:allowBackup="true".
public class LockScreenActivity extends AppCompatActivity {
    /**
     * Intent extra (boolean). True when started by {@link MainActivity} to re-lock an already
     * running diary; false/absent for a normal launch from the home screen.
     */
    static final String EXTRA_RELOCK = "androidsamples.java.DigitalDiary.EXTRA_RELOCK";

    /** Digits entered so far (no on-screen feedback is shown). */
    private String str = "";
    /** Hard-coded PIN. Only digits 1-6 can be entered from the keypad. */
    private final String PASSWORD = "52463";
    /** Number of wrong attempts since this Activity was created. */
    private int count = 0;
    /** True in relock mode (see {@link #EXTRA_RELOCK}). */
    private boolean relock;

    /** @return an Intent that shows the lock screen on top of the running diary (relock mode). */
    static Intent newRelockIntent(Context context) {
        return new Intent(context, LockScreenActivity.class).putExtra(EXTRA_RELOCK, true);
    }

    /**
     * Sets the black status bar, wires up the six digit buttons and the check button, and in
     * relock mode makes Back hide the app instead of revealing the diary underneath.
     */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_lock_screen);
        relock = getIntent().getBooleanExtra(EXTRA_RELOCK, false);

        if (relock) {
            // MainActivity is directly underneath; finishing this Activity would show it.
            getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
                @Override
                public void handleOnBackPressed() {
                    moveTaskToBack(true);
                }
            });
        }

        // NOTE: SDK check is always true now (minSdk 21 == LOLLIPOP); Resources.getColor(int)
        //  is deprecated, ContextCompat.getColor is the replacement.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            getWindow().setStatusBarColor(getResources().getColor(R.color.black));
        }

        Button bt1,bt2,bt3,bt4,bt5,bt6;
        bt1 = this.findViewById(R.id.lock_btn1);
        bt2 = this.findViewById(R.id.lock_btn2);
        bt3 = this.findViewById(R.id.lock_btn3);
        bt4 = this.findViewById(R.id.lock_btn4);
        bt5 = this.findViewById(R.id.lock_btn5);
        bt6 = this.findViewById(R.id.lock_btn6);

        // Each key appends its digit; input length is unbounded until the check button is pressed.
        bt1.setOnClickListener(v -> {
            str += "1";
        });
        bt2.setOnClickListener(v -> {
            str += "2";
        });
        bt3.setOnClickListener(v -> {
            str += "3";
        });
        bt4.setOnClickListener(v -> {
            str += "4";
        });
        bt5.setOnClickListener(v -> {
            str += "5";
        });
        bt6.setOnClickListener(v -> {
            str += "6";
        });
        this.findViewById(R.id.lock_check).setOnClickListener(v -> {
            if(str.equals(PASSWORD)){
                AppLock.markUnlocked();
                Toast.makeText(this, "Welcome Back", Toast.LENGTH_SHORT).show();
                if (relock) {
                    // The diary is already running underneath: just uncover it.
                    finish();
                } else {
                    Intent intent = new Intent(v.getContext(), MainActivity.class);
                    // NEW_TASK | CLEAR_TASK: replace this task with MainActivity so Back exits the
                    // app instead of returning to the lock screen.
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                    startActivity(intent);
                }
                overridePendingTransition(R.anim.fade_in, R.anim.fade_out);
            }
            else{
                count++;
                str = "";
                Toast.makeText(this, "Incorrect Password", Toast.LENGTH_SHORT).show();
                // After 3 wrong attempts, close the app: finishAffinity() finishes this Activity
                // and every Activity below it in the task (including MainActivity in relock
                // mode). The app stays locked.
                // NOTE: the user can relaunch and retry immediately, so this is not a real lockout.
                if(count > 2) {
                    finishAffinity();
                }
            }
        });
    }
}