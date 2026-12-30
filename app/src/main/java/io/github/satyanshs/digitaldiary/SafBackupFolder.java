package io.github.satyanshs.digitaldiary;

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.UriPermission;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.IOException;

/** A folder that the user chose with the system's folder picker (ACTION_OPEN_DOCUMENT_TREE). */
final class SafBackupFolder implements BackupFolder {
  /** Has no type of its own, and with a wrong one some file apps would append an extension. */
  private static final String MIME_TYPE = "application/octet-stream";
  private static final int PERMISSIONS =
      Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION;

  private final Context mContext;
  private final ContentResolver mResolver;
  private final Uri mTree;

  SafBackupFolder(@NonNull Context context, @NonNull Uri tree) {
    mContext = context;
    mResolver = context.getContentResolver();
    mTree = tree;
  }

  /** Keeps the permission for the folder across restarts of the phone. */
  void keepPermission() throws LostException {
    try {
      mResolver.takePersistableUriPermission(mTree, PERMISSIONS);
    } catch (SecurityException e) {
      throw new LostException(e);
    }
  }

  void releasePermission() {
    try {
      mResolver.releasePersistableUriPermission(mTree, PERMISSIONS);
    } catch (SecurityException e) {
      // It was gone already.
    }
  }

  /**
   * Makes sure that the folder can be used.
   *
   * @return its name
   */
  @NonNull
  String check() throws LostException {
    boolean permitted = false;
    for (UriPermission permission : mResolver.getPersistedUriPermissions()) {
      permitted |= permission.getUri().equals(mTree) && permission.isReadPermission()
          && permission.isWritePermission();
    }
    if (!permitted) throw new LostException(null);
    Document folder;
    try {
      folder = query(DocumentsContract.getTreeDocumentId(mTree));
    } catch (RuntimeException e) {
      throw new LostException(e);
    }
    if (folder == null) throw new LostException(null);
    return folder.name;
  }

  @NonNull
  @Override
  public Document create(@NonNull String name) throws IOException {
    try {
      Uri uri = DocumentsContract.createDocument(mResolver,
          uri(DocumentsContract.getTreeDocumentId(mTree)), MIME_TYPE, name);
      if (uri == null) throw new IOException("Cannot create a file");
      Document created = find(DocumentsContract.getDocumentId(uri));
      if (created == null) throw new IOException("Cannot find the new file");
      return created;
    } catch (RuntimeException e) {
      throw new IOException("Cannot create a file", e);
    }
  }

  @Nullable
  @Override
  public Document find(@NonNull String id) {
    try {
      return query(id);
    } catch (RuntimeException e) {
      return null; // how some apps say that there is no such file
    }
  }

  @Nullable
  private Document query(@NonNull String id) {
    String[] columns = {DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        DocumentsContract.Document.COLUMN_SIZE};
    try (Cursor c = mResolver.query(uri(id), columns, null, null, null)) {
      if (c == null || !c.moveToFirst()) return null;
      String name = c.getString(0);
      return new Document(id, name == null ? "" : name, c.isNull(1) ? -1 : c.getLong(1));
    }
  }

  @NonNull
  @Override
  public BackupTarget file(@NonNull String id) {
    return new UriFile(mContext, uri(id));
  }

  @NonNull
  private Uri uri(@NonNull String id) {
    return DocumentsContract.buildDocumentUriUsingTree(mTree, id);
  }
}
