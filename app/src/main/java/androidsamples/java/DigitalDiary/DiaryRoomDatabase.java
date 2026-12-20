package androidsamples.java.DigitalDiary;

import androidx.room.Database;
import androidx.room.RoomDatabase;
import androidx.room.TypeConverters;

/**
 * The Room database definition: one table ({@link DiaryEntry}) and one DAO.
 *
 * <p>Layer: {@link DiaryEntry} &rarr; {@link DiaryEntryDAO} &rarr; <b>database</b> &rarr;
 * {@link DiaryRepository} &rarr; {@link AppViewModel} &rarr; UI. The single instance is built
 * by {@link DiaryRepository} (file name {@code digital_diary_table}).
 *
 * <p><b>Schema version 1.</b> Any change to {@link DiaryEntry}'s columns requires bumping
 * {@code version} and supplying a {@code Migration} to {@code Room.databaseBuilder(...)} in
 * {@link DiaryRepository}; otherwise Room throws on open for existing users. Avoid
 * {@code fallbackToDestructiveMigration()} - it would silently wipe users' diaries.
 * {@code exportSchema = false} means no schema JSON is kept in the repo to diff against.
 *
 * <p>{@link DiaryTypeConverters} lets Room store {@link java.util.UUID} fields as TEXT.
 */
@Database(entities = {DiaryEntry.class}, version = 1, exportSchema = false)
@TypeConverters(DiaryTypeConverters.class)
public abstract class DiaryRoomDatabase extends RoomDatabase {
    /** @return the DAO for {@code diary_table} (name is a leftover from a "journal" app template). */
    public abstract DiaryEntryDAO journalEntryDao();
}
