package io.github.satyanshs.digitaldiary;

import androidx.annotation.NonNull;
import androidx.room.TypeConverter;

import java.util.UUID;

/**
 * Room type converters registered on {@link DiaryRoomDatabase}. SQLite has no UUID type, so
 * {@link UUID} fields of {@link DiaryEntry} ({@code id}, {@code group}) and UUID query
 * parameters in {@link DiaryEntryDAO} are stored/compared as their canonical TEXT form
 * (e.g. {@code 843e44ed-6e97-4930-858f-12ead8dea0bf}).
 */
public class DiaryTypeConverters {
    /** TEXT column value &rarr; UUID. Throws {@link IllegalArgumentException} on malformed text. */
    @TypeConverter
    public UUID toUUID(@NonNull String uuid) {
        return UUID.fromString(uuid);
    }

    /** UUID &rarr; TEXT column value. */
    @TypeConverter
    public String fromUUID(@NonNull UUID uuid) {
        return uuid.toString();
    }
}