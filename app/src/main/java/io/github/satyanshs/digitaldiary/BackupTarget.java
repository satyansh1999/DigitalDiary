package io.github.satyanshs.digitaldiary;

import androidx.annotation.NonNull;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/** The file a backup or an export is written to. An interface, so tests need no Android. */
interface BackupTarget {
  /** Empties the file. */
  @NonNull
  OutputStream openOutput() throws IOException;

  @NonNull
  InputStream openInput() throws IOException;

  /** Never throws; not every app that offers files can delete them. */
  void delete();
}
