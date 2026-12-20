package androidsamples.java.DigitalDiary;

import android.app.Application;

/**
 * Custom {@link Application} (registered via {@code android:name} in AndroidManifest.xml).
 * Its only job is to initialise the {@link DiaryRepository} singleton before any Activity,
 * Fragment or {@link AppViewModel} asks for it.
 */
public class DiaryApplication extends Application {
  /** Runs once per process, before any Activity is created. Initialises the repository/DB. */
  @java.lang.Override
  public void onCreate() {
    super.onCreate();
    DiaryRepository.init(this);
  }
}
