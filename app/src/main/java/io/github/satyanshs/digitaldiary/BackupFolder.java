package io.github.satyanshs.digitaldiary;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.IOException;

/**
 * The folder of the automatic backups. An interface, so tests need no Android; the real one is
 * {@link SafBackupFolder}. Nothing here can list the files in it.
 */
interface BackupFolder {

  /** The folder was deleted or renamed, its app is gone, or the permission was taken back. */
  final class LostException extends IOException {
    LostException(@Nullable Throwable cause) {
      super("The folder is not available", cause);
    }
  }

  /** A file in the folder. */
  final class Document {
    /** Stays the same as long as the file is neither renamed nor moved. */
    @NonNull final String id;
    @NonNull final String name;
    /** In bytes, or -1 if unknown. */
    final long size;

    Document(@NonNull String id, @NonNull String name, long size) {
      this.id = id;
      this.name = name;
      this.size = size;
    }
  }

  /** Creates an empty file. The app of the folder may give it a slightly different name. */
  @NonNull
  Document create(@NonNull String name) throws IOException;

  /** @return null if the file no longer exists, or not in this folder */
  @Nullable
  Document find(@NonNull String id);

  @NonNull
  BackupTarget file(@NonNull String id);
}
