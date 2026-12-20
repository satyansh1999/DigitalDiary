package androidsamples.java.DigitalDiary;

import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.widget.Button;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

/**
 * Launcher Activity: a PIN pad (buttons 1-6 plus a check button) that must be passed before
 * {@link MainActivity} is shown.
 *
 * <p>Flow: each digit button appends to {@link #str}; the check button compares it with
 * {@link #PASSWORD}. On success it starts {@link MainActivity} in a fresh task (so Back does not
 * return here). On failure it clears the input, and after 3 wrong attempts it kills the process.
 *
 * <p>Nothing is persisted: no SharedPreferences, and the attempt counter resets whenever the
 * Activity is recreated.
 */
// TODO (security): this is a UI gate only, not real protection:
//  - the PIN is hard-coded in source/APK (anyone can read it from the APK) and cannot be changed by the user;
//  - MainActivity is exported with an intent filter in AndroidManifest.xml, so it can be
//    started directly (e.g. `adb shell am start` or another app), skipping this screen;
//  - the app does not re-lock when it returns from the background;
//  - the diary DB itself is unencrypted and android:allowBackup="true".
//  Consider a user-set PIN stored as a salted hash (or BiometricPrompt / device credential),
//  making MainActivity non-exported, and re-locking in onStop/onStart.
public class LockScreenActivity extends AppCompatActivity {
    /** Digits entered so far (no on-screen feedback is shown). */
    private String str = "";
    /** Hard-coded PIN. Only digits 1-6 can be entered from the keypad. */
    private final String PASSWORD = "52463";
    /** Number of wrong attempts since this Activity was created. */
    private int count = 0;

    /** Sets the black status bar and wires up the six digit buttons and the check button. */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_lock_screen);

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
                Intent intent = new Intent(v.getContext(), MainActivity.class);
                Toast.makeText(this, "Welcome Back", Toast.LENGTH_SHORT).show();
                // NEW_TASK | CLEAR_TASK: replace this task with MainActivity so Back exits the
                // app instead of returning to the lock screen.
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                startActivity(intent);
                overridePendingTransition(R.anim.fade_in, R.anim.fade_out);
            }
            else{
                count++;
                str = "";
                Toast.makeText(this, "Incorrect Password", Toast.LENGTH_SHORT).show();
                // After 3 wrong attempts, close the app.
                // NOTE: System.exit only kills the process; the user can relaunch and retry
                //  immediately, so this is not a real lockout.
                if(count > 2) {
                    this.finish();
                    System.exit(0);
                }
            }
        });
    }
}