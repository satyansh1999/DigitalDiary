package io.github.satyanshs.digitaldiary;

import androidx.annotation.Nullable;
import androidx.room.TypeConverter;

import java.util.UUID;

/**
 * Room type converters registered on {@link DiaryRoomDatabase}. SQLite has no UUID type, so
 * {@link UUID} fields of {@link DiaryEntry} ({@code id}, {@code group}) and UUID query
 * parameters in {@link DiaryEntryDAO} are stored/compared as their canonical TEXT form
 * (e.g. {@code 843e44ed-6e97-4930-858f-12ead8dea0bf}).
 */
public class DiaryTypeConverters {
    /**
     * TEXT column value &rarr; UUID. Null-safe: {@code null} or blank text gives {@code null}
     * (the {@code group} column is nullable, and a row imported with an empty group must not crash
     * the app). Throws {@link IllegalArgumentException} on other malformed text.
     */
    @TypeConverter
    @Nullable
    public UUID toUUID(@Nullable String uuid) {
        if (uuid == null || uuid.trim().isEmpty()) return null;
        return UUID.fromString(uuid.trim());
    }

    /** UUID &rarr; TEXT column value; {@code null} stays {@code null}. */
    @TypeConverter
    @Nullable
    public String fromUUID(@Nullable UUID uuid) {
        return uuid == null ? null : uuid.toString();
    }
}