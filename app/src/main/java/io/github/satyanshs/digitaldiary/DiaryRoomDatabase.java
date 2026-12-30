package io.github.satyanshs.digitaldiary;

import android.database.Cursor;

import androidx.annotation.NonNull;
import androidx.room.Database;
import androidx.room.RoomDatabase;
import androidx.room.TypeConverters;
import androidx.sqlite.db.SupportSQLiteDatabase;

/**
 * The Room database definition: {@link DiaryEntry} ({@code diary_table}),
 * {@link EntryDraft} ({@code entry_draft}) and one DAO.
 *
 * <p>Layer: {@link DiaryEntry} &rarr; {@link DiaryEntryDAO} &rarr; <b>database</b> &rarr;
 * {@link DiaryRepository} &rarr; {@link AppViewModel} &rarr; UI. The single instance is built
 * by {@link DiaryRepository} (file name {@code digital_diary.db}) with
 * {@link Migrations#ALL} and {@link #SECURE_DELETE}.
 *
 * <p><b>Schema version 3</b> (app v6.0; 2 was v5.x, 1 was v1.0-v4.0). Any change to an entity's
 * columns requires bumping {@code version}, adding a {@code Migration} to {@link Migrations} and
 * a case to {@code MigrationTest}; otherwise Room throws on open for existing users. Never use
 * {@code fallbackToDestructiveMigration()} - it would silently wipe users' diaries. Room exports
 * each version's schema to {@code app/schemas/} (committed) so changes can be reviewed and
 * tested.
 *
 * <p>{@link DiaryTypeConverters} lets Room store {@link java.util.UUID} fields as TEXT.
 */
@Database(entities = {DiaryEntry.class, EntryDraft.class, TrashedEntry.class},
        version = 3, exportSchema = true)
@TypeConverters(DiaryTypeConverters.class)
public abstract class DiaryRoomDatabase extends RoomDatabase {
    /** @return the DAO for {@code diary_table} and {@code entry_draft}. */
    public abstract DiaryEntryDAO diaryEntryDao();

    /**
     * Turns on {@code PRAGMA secure_delete} for the connection Room writes through, so SQLite
     * overwrites deleted content with zeros instead of leaving it in free pages of the file.
     * (The pragma is per connection; Room's read-only connections never delete anything.)
     */
    public static final RoomDatabase.Callback SECURE_DELETE = new RoomDatabase.Callback() {
        @Override
        public void onOpen(@NonNull SupportSQLiteDatabase db) {
            // A pragma that returns a row must be run as a query on Android, not execSQL.
            try (Cursor c = db.query("PRAGMA secure_delete = ON")) {
                c.moveToFirst();
            }
        }
    };
}
