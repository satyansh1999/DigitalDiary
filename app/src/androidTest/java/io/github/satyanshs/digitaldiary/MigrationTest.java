package io.github.satyanshs.digitaldiary;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.database.Cursor;

import androidx.room.Room;
import androidx.room.testing.MigrationTestHelper;
import androidx.sqlite.db.SupportSQLiteDatabase;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;
import java.util.UUID;

/**
 * Instrumented test of {@link Migrations}: creates a database with the exported schema 1
 * ({@code app/schemas/.../1.json}), seeds it like v4.0 would, migrates it and lets
 * {@link MigrationTestHelper} validate the result against the exported schemas. Then opens it with Room as
 * the app does. Run with {@code ./gradlew connectedDebugAndroidTest}.
 */
@RunWith(AndroidJUnit4.class)
public class MigrationTest {
  private static final String DB = "migration-test.db";
  private static final UUID FOLDER = UUID.fromString("11111111-2222-3333-4444-555555555555");
  private static final UUID ENTRY = UUID.fromString("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee");

  @Rule
  public final MigrationTestHelper helper = new MigrationTestHelper(
      InstrumentationRegistry.getInstrumentation(), DiaryRoomDatabase.class);

  private static void insertV1(SupportSQLiteDatabase db, UUID id, UUID group, String desc,
                               String text, int day, int month, int year) {
    // Raw SQL: "group" and "desc" are SQL keywords and need quoting (ContentValues does not).
    db.execSQL("INSERT INTO diary_table (`id`, `group`, `desc`, `text`, `day`, `month`, `year`)"
        + " VALUES (?, ?, ?, ?, ?, ?, ?)", new Object[]{id.toString(),
        group == null ? null : group.toString(), desc, text, day, month, year});
  }

  @Test
  public void migrate1To2_keepsDataAppliesDefaultsAndAddsIndex() throws Exception {
    try (SupportSQLiteDatabase v1 = helper.createDatabase(DB, 1)) {
      insertV1(v1, FOLDER, DiaryEntry.FOLDER_GROUP, "", "", 1, 2, 2024);
      insertV1(v1, ENTRY, FOLDER, "Title, \"quoted\"", "Body\nline two", 14, 2, 2024);
    }

    SupportSQLiteDatabase v2 = helper.runMigrationsAndValidate(DB, 2, true,
        Migrations.MIGRATION_1_2);

    try (Cursor c = v2.query("SELECT id, `group`, `desc`, text, day, month, year, created_at,"
        + " updated_at, favorite, mood FROM diary_table WHERE id = ?",
        new Object[]{ENTRY.toString()})) {
      assertTrue(c.moveToFirst());
      assertEquals(FOLDER.toString(), c.getString(1));
      assertEquals("Title, \"quoted\"", c.getString(2));
      assertEquals("Body\nline two", c.getString(3));
      assertEquals(14, c.getInt(4));
      assertEquals(2, c.getInt(5));
      assertEquals(2024, c.getInt(6));
      assertEquals(0L, c.getLong(7));
      assertEquals(0L, c.getLong(8));
      assertEquals(0, c.getInt(9));
      assertTrue(c.isNull(10));
    }
    try (Cursor c = v2.query("SELECT COUNT(*) FROM diary_table")) {
      assertTrue(c.moveToFirst());
      assertEquals(2, c.getInt(0));
    }
    try (Cursor c = v2.query("SELECT name FROM sqlite_master WHERE type = 'index'"
        + " AND name = 'index_diary_table_group'")) {
      assertTrue(c.moveToFirst());
    }
    try (Cursor c = v2.query("SELECT COUNT(*) FROM entry_draft")) {
      assertTrue(c.moveToFirst());
      assertEquals(0, c.getInt(0));
    }
    v2.close();
  }

  @Test
  public void migrate2To3_keepsEntriesAndDraftsAndAddsTagsAndTrash() throws Exception {
    try (SupportSQLiteDatabase v2 = helper.createDatabase(DB, 2)) {
      insertV1(v2, ENTRY, FOLDER, "Title", "Body #tag", 14, 2, 2024);
      v2.execSQL("UPDATE diary_table SET mood = 4, favorite = 1, created_at = 5, updated_at = 6");
      v2.execSQL("INSERT INTO entry_draft (draft_key, folder_id, text, year, month, day, favorite,"
          + " updated_at) VALUES (?, ?, 'unsaved', 2024, 2, 15, 0, 9)",
          new Object[]{FOLDER + "/new", FOLDER.toString()});
    }
    SupportSQLiteDatabase v3 = helper.runMigrationsAndValidate(DB, 3, true,
        Migrations.MIGRATION_2_3);
    try (Cursor c = v3.query("SELECT `desc`, text, mood, favorite, created_at, updated_at, tags"
        + " FROM diary_table")) {
      assertTrue(c.moveToFirst());
      assertEquals("Title", c.getString(0));
      assertEquals("Body #tag", c.getString(1));
      assertEquals(4, c.getInt(2));
      assertEquals(1, c.getInt(3));
      assertEquals(5L, c.getLong(4));
      assertEquals(6L, c.getLong(5));
      assertEquals("", c.getString(6));
    }
    try (Cursor c = v3.query("SELECT text, tags FROM entry_draft")) {
      assertTrue(c.moveToFirst());
      assertEquals("unsaved", c.getString(0));
      assertEquals("", c.getString(1));
    }
    try (Cursor c = v3.query("SELECT COUNT(*) FROM trash_table")) {
      assertTrue(c.moveToFirst());
      assertEquals(0, c.getInt(0));
    }
    v3.close();
  }

  /** Opens the migrated file through Room exactly as the app does and reads it with the DAO. */
  @Test
  public void migratedDatabaseOpensWithRoom() throws Exception {
    try (SupportSQLiteDatabase v1 = helper.createDatabase(DB, 1)) {
      insertV1(v1, FOLDER, DiaryEntry.FOLDER_GROUP, "", "", 1, 2, 2024);
      insertV1(v1, ENTRY, FOLDER, "Title", "Body", 14, 2, 2024);
    }
    Context context = ApplicationProvider.getApplicationContext();
    DiaryRoomDatabase db = Room.databaseBuilder(context, DiaryRoomDatabase.class, DB)
        .addMigrations(Migrations.ALL)
        .addCallback(DiaryRoomDatabase.SECURE_DELETE)
        .allowMainThreadQueries()
        .build();
    try {
      DiaryEntry entry = db.diaryEntryDao().getEntryNow(ENTRY);
      assertEquals("Title", entry.getDesc());
      assertEquals("Body", entry.getText());
      assertEquals(FOLDER, entry.getGroup());
      assertFalse(entry.isFavorite());
      assertNull(entry.getMood());
      assertEquals(0L, entry.getCreatedAt());
      List<DiaryEntry> all = db.diaryEntryDao().getAllEntriesNow();
      assertEquals(2, all.size());
      try (Cursor c = db.getOpenHelper().getWritableDatabase().query("PRAGMA secure_delete")) {
        assertTrue(c.moveToFirst());
        assertEquals(1, c.getInt(0));
      }
    } finally {
      db.close();
      context.deleteDatabase(DB);
    }
  }
}
