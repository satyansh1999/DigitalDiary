package io.github.satyanshs.digitaldiary;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;

import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SdkSuppress;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;

/**
 * Instrumented test of the launcher aliases: the manifest declares one alias per
 * {@link LauncherAliases.Option}, each targeting {@link LockScreenActivity}, and
 * {@link LauncherAliases#apply} leaves exactly one launcher entry.
 */
@RunWith(AndroidJUnit4.class)
public class LauncherAliasesDeviceTest {
  private final Context mContext = ApplicationProvider.getApplicationContext();

  @After
  public void restoreDefault() {
    LauncherAliases.apply(mContext, LauncherAliases.Option.DEFAULT);
  }

  @Test
  @SdkSuppress(minSdkVersion = 24) // MATCH_DISABLED_COMPONENTS
  public void everyOptionIsAnAliasOfTheLockScreen() throws Exception {
    PackageManager pm = mContext.getPackageManager();
    for (LauncherAliases.Option option : LauncherAliases.Option.values()) {
      ComponentName name = new ComponentName(mContext.getPackageName(),
          "io.github.satyanshs.digitaldiary." + option.aliasName);
      ActivityInfo info = pm.getActivityInfo(name, PackageManager.MATCH_DISABLED_COMPONENTS);
      assertNotNull(info);
      assertEquals(LockScreenActivity.class.getName(), info.targetActivity);
      assertTrue(option + " exported", info.exported);
    }
    // The lock screen itself is not exported and has no launcher filter.
    ActivityInfo lock = pm.getActivityInfo(
        new ComponentName(mContext, LockScreenActivity.class), 0);
    assertFalse(lock.exported);
  }

  @Test
  public void applySwitchesTheSingleLauncherEntry() {
    for (LauncherAliases.Option option : LauncherAliases.Option.values()) {
      LauncherAliases.apply(mContext, option);
      assertEquals(option, LauncherAliases.current(mContext));
      assertEquals(option.key, PrivacyPrefs.get(mContext).getLauncherAlias());
      List<ResolveInfo> launchers = launcherEntries();
      assertEquals("launcher entries after choosing " + option, 1, launchers.size());
      assertEquals("io.github.satyanshs.digitaldiary." + option.aliasName,
          launchers.get(0).activityInfo.name);
    }
    LauncherAliases.apply(mContext, LauncherAliases.Option.DEFAULT);
    assertEquals(LauncherAliases.Option.DEFAULT, LauncherAliases.current(mContext));
  }

  private List<ResolveInfo> launcherEntries() {
    Intent intent = new Intent(Intent.ACTION_MAIN)
        .addCategory(Intent.CATEGORY_LAUNCHER)
        .setPackage(mContext.getPackageName());
    return mContext.getPackageManager().queryIntentActivities(intent, 0);
  }
}
