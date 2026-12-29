package io.github.satyanshs.digitaldiary;

import android.content.ContentResolver;
import android.content.Context;
import android.net.Uri;
import android.provider.DocumentsContract;

import androidx.annotation.NonNull;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/** A file that the user chose or created with the system's file picker. */
final class UriFile implements BackupTarget {
  private final ContentResolver mResolver;
  private final Uri mUri;

  UriFile(@NonNull Context context, @NonNull Uri uri) {
    mResolver = context.getContentResolver();
    mUri = uri;
  }

  /** "wt" (truncate) where supported, else "w" (a freshly created document is empty anyway). */
  @NonNull
  @Override
  public OutputStream openOutput() throws IOException {
    OutputStream out;
    try {
      out = mResolver.openOutputStream(mUri, "wt");
    } catch (FileNotFoundException | IllegalArgumentException | UnsupportedOperationException e) {
      out = mResolver.openOutputStream(mUri, "w");
    }
    if (out == null) throw new IOException("Cannot open the file for writing");
    return out;
  }

  @NonNull
  @Override
  public InputStream openInput() throws IOException {
    InputStream in = mResolver.openInputStream(mUri);
    if (in == null) throw new IOException("Cannot open the file for reading");
    return in;
  }

  @Override
  public void delete() {
    try {
      DocumentsContract.deleteDocument(mResolver, mUri);
    } catch (Exception e) {
      // The file stays, incomplete.
    }
  }
}
