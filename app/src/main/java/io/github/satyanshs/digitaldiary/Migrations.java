package io.github.satyanshs.digitaldiary;

import androidx.annotation.NonNull;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

/**
 * Room schema migrations of {@link DiaryRoomDatabase}, registered by {@link DiaryRepository}.
 * Each one is covered by {@code MigrationTest} against the schemas exported to
 * {@code app/schemas/}. The SQL must produce exactly the schema Room expects (compare with the
 * {@code createSql} of the newer schema JSON), or Room throws on open.
 */
public final class Migrations {

  private Migrations() {}

  /**
   * 1 &rarr; 2 (v5.0): {@code diary_table} gets {@code created_at}, {@code updated_at},
   * {@code favorite} (all {@code INTEGER NOT NULL DEFAULT 0}) and {@code mood} (nullable
   * {@code INTEGER}), plus an index on {@code group}; new table {@code entry_draft}. Existing rows
   * keep their data; their timestamps are 0 ("unknown").
   */
  public static final Migration MIGRATION_1_2 = new Migration(1, 2) {
    @Override
    public void migrate(@NonNull SupportSQLiteDatabase db) {
      db.execSQL("ALTER TABLE `diary_table` ADD COLUMN `created_at` INTEGER NOT NULL DEFAULT 0");
      db.execSQL("ALTER TABLE `diary_table` ADD COLUMN `updated_at` INTEGER NOT NULL DEFAULT 0");
      db.execSQL("ALTER TABLE `diary_table` ADD COLUMN `favorite` INTEGER NOT NULL DEFAULT 0");
      db.execSQL("ALTER TABLE `diary_table` ADD COLUMN `mood` INTEGER");
      db.execSQL("CREATE INDEX IF NOT EXISTS `index_diary_table_group` ON `diary_table` (`group`)");
      db.execSQL(CREATE_ENTRY_DRAFT_V2);
    }
  };

  /** {@code entry_draft} as created by schema 2 (copied from {@code schemas/.../2.json}). */
  static final String CREATE_ENTRY_DRAFT_V2 = "CREATE TABLE IF NOT EXISTS `entry_draft` ("
      + "`draft_key` TEXT NOT NULL, `folder_id` TEXT NOT NULL, `entry_id` TEXT, `title` TEXT, "
      + "`text` TEXT, `year` INTEGER NOT NULL, `month` INTEGER NOT NULL, `day` INTEGER NOT NULL, "
      + "`mood` INTEGER, `favorite` INTEGER NOT NULL, `updated_at` INTEGER NOT NULL, "
      + "PRIMARY KEY(`draft_key`))";

  /** Every migration, in order; pass to {@code Room.databaseBuilder(...).addMigrations}. */
  public static final Migration[] ALL = {MIGRATION_1_2};
}
