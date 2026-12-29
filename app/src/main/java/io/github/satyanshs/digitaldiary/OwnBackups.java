package io.github.satyanshs.digitaldiary;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import java.io.IOException;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * The files that the automatic backup has made in its folder: writes a new one and deletes the old
 * ones (pure Java).
 *
 * <p>The app deletes a file only if it remembers having created it, its name is one that only the
 * automatic backup gives, and name and size are still the same. It never looks at what else is in
 * the folder. After installing the app again it remembers none, so files from before stay.
 */
final class OwnBackups {

  /** Where the list is kept between two backups. */
  interface Store {
    @Nullable
    String read();

    void write(@NonNull String files) throws IOException;
  }

  /** How many files are kept. */
  static final int KEEP = 5;

  /** Unlike a manual export, DigitalDiary-2026-12-20.ddbackup. */
  private static final Pattern NAME =
      Pattern.compile("DigitalDiary-auto-\\d{4}-\\d{2}-\\d{2}-\\d{6}\\.ddbackup");

  private static final class OwnFile {
    final String id;
    final String name;
    /** -1 if unknown. */
    long size = -1;
    /** False while it is being written, and for good if the app was closed then. */
    boolean complete;

    OwnFile(String id, String name) {
      this.id = id;
      this.name = name;
    }

    /** Whether the user has left it as it was. If not, it is no longer the app's to delete. */
    boolean isUnchanged(@Nullable BackupFolder.Document document) {
      return document != null && isOwnName(name) && document.name.equals(name)
          && (!complete || size < 0 || document.size < 0 || document.size == size);
    }
  }

  private final Store mStore;
  /** In the order in which they were written, which stays right when the clock is changed. */
  private final List<OwnFile> mFiles;

  OwnBackups(@NonNull Store store) {
    mStore = store;
    mFiles = decode(store.read());
  }

  @NonNull
  static String fileName(@NonNull Date now) {
    return "DigitalDiary-auto-" + new SimpleDateFormat("yyyy-MM-dd-HHmmss", Locale.US).format(now)
        + BackupController.FILE_EXTENSION;
  }

  static boolean isOwnName(@NonNull String name) {
    return NAME.matcher(name).matches();
  }

  /** How many complete backups it remembers. */
  int count() {
    int count = 0;
    for (OwnFile file : mFiles) if (file.complete) count++;
    return count;
  }

  /** Writes a new backup and checks it. If that fails, the older ones are untouched. */
  void write(@NonNull BackupFolder folder, @NonNull List<DiaryEntry> entries,
             @NonNull char[] password, @NonNull Date now) throws Exception {
    write(folder, entries, password, now, BackupCrypto.DEFAULT_ITERATIONS);
  }

  @VisibleForTesting
  void write(@NonNull BackupFolder folder, @NonNull List<DiaryEntry> entries,
             @NonNull char[] password, @NonNull Date now, int iterations) throws Exception {
    deleteIncomplete(folder);
    BackupFolder.Document created = folder.create(fileName(now));
    // Remembered before anything is written: if the app is closed now, the next run deletes it.
    OwnFile file = new OwnFile(created.id, created.name);
    mFiles.add(file);
    BackupTarget target = folder.file(created.id);
    try {
      store();
      BackupWriter.writeAndVerify(target, entries, password, iterations);
    } catch (Exception e) {
      target.delete();
      throw e;
    }
    BackupFolder.Document written = folder.find(created.id);
    file.size = written == null ? -1 : written.size;
    file.complete = true;
    store();
  }

  /** Deletes the oldest ones beyond {@link #KEEP}. Call only after a new one is complete. */
  void deleteOld(@NonNull BackupFolder folder) throws IOException {
    for (OwnFile file : new ArrayList<>(mFiles)) {
      if (!file.isUnchanged(folder.find(file.id))) mFiles.remove(file);
    }
    while (mFiles.size() > KEEP) folder.file(mFiles.remove(0).id).delete();
    store();
  }

  private void deleteIncomplete(@NonNull BackupFolder folder) throws IOException {
    for (OwnFile file : new ArrayList<>(mFiles)) {
      if (file.complete) continue;
      if (file.isUnchanged(folder.find(file.id))) folder.file(file.id).delete();
      mFiles.remove(file);
    }
    store();
  }

  // One line per file: id, name, size and whether it is complete, separated by spaces. No line
  // break at the end: SharedPreferences would add spaces after it when they are read from the disk.

  private void store() throws IOException {
    StringBuilder out = new StringBuilder();
    for (OwnFile file : mFiles) {
      if (out.length() > 0) out.append('\n');
      out.append(URLEncoder.encode(file.id, "UTF-8")).append(' ')
          .append(URLEncoder.encode(file.name, "UTF-8")).append(' ')
          .append(file.size).append(' ').append(file.complete);
    }
    mStore.write(out.toString());
  }

  @NonNull
  private static List<OwnFile> decode(@Nullable String stored) {
    List<OwnFile> files = new ArrayList<>();
    if (stored == null) return files;
    try {
      for (String line : stored.split("\n")) {
        if (line.trim().isEmpty()) continue;
        String[] parts = line.split(" ");
        OwnFile file = new OwnFile(URLDecoder.decode(parts[0], "UTF-8"),
            URLDecoder.decode(parts[1], "UTF-8"));
        file.size = Long.parseLong(parts[2]);
        file.complete = Boolean.parseBoolean(parts[3]);
        files.add(file);
      }
    } catch (IOException | RuntimeException e) {
      files.clear(); // then no file is deleted
    }
    return files;
  }
}
