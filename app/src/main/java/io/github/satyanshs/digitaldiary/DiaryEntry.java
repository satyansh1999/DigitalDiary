package io.github.satyanshs.digitaldiary;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

import java.util.UUID;

/**
 * Room entity for the single table ({@code diary_table}) that stores everything in the app.
 *
 * <p>Layer: <b>Room entity</b> &rarr; {@link DiaryEntryDAO} &rarr; {@link DiaryRoomDatabase}
 * &rarr; {@link DiaryRepository} &rarr; {@link AppViewModel} &rarr; Fragments/Activities.
 *
 * <p>The same table holds two kinds of rows, distinguished only by the {@code group} column:
 * <ul>
 *   <li><b>Month folders</b>: rows whose {@code group} equals the sentinel UUID
 *       {@link #FOLDER_GROUP}. Only their
 *       {@code month}/{@code year} are meaningful; {@code text}/{@code desc} stay empty. They are
 *       created/edited by {@link MonthPickerSheet} and listed by {@link MonthFragment}.</li>
 *   <li><b>Day entries</b>: rows whose {@code group} is the {@code id} of the month folder they
 *       belong to. Created/edited by {@link DayEditFragment}, listed by {@link DayFragment}.</li>
 * </ul>
 *
 * <p>UUID columns are persisted as TEXT via {@link DiaryTypeConverters}.
 *
 * <p>Any change to the fields/columns here changes the DB schema: bump the {@code version} in
 * {@link DiaryRoomDatabase} and add a Room {@code Migration}, otherwise existing installs will
 * crash on open. The backup format in {@link DiaryBackup} also serialises every field
 * positionally and must be updated together with this class.
 */
@Entity(tableName = "diary_table")
public class DiaryEntry {
    /**
     * Value of the {@code group} column that marks a row as a month folder (rather than a day
     * entry). <b>Never change this value</b>: it is stored in every existing database row and
     * every exported backup file, so changing it would turn all existing folders into orphans.
     */
    public static final UUID FOLDER_GROUP = UUID.fromString("843e44ed-6e97-4930-858f-12ead8dea0bf");

    /** Primary key ({@code id} column). Random UUID generated in the constructor. */
    // NOTE: unlike the other fields this one is public; Room uses it directly, while the rest of
    // the app goes through getId()/setId().
    @PrimaryKey
    @ColumnInfo(name = "id")
    @NonNull
    public UUID mId;

    /**
     * {@code group} column. For a month folder this is the sentinel {@link #FOLDER_GROUP};
     * for a day entry it is the {@code id} of its parent month folder.
     * ({@code group} is an SQL keyword, hence the back-ticks in the DAO queries.)
     */
    @ColumnInfo(name = "group")
    private UUID mGroup;

    /** {@code text} column: the body of a day entry. Empty for month folders. */
    @ColumnInfo(name = "text")
    private String mText;

    /** {@code desc} column: the short title/description of a day entry. Empty for month folders. */
    @ColumnInfo(name = "desc")
    private String mDesc;

    /** {@code day} column: day of month, 1-31 (not meaningful for month folders). */
    @ColumnInfo(name = "day")
    private int mDay;

    /**
     * {@code month} column: <b>0-based</b> month (0 = January ... 11 = December), matching
     * {@link java.util.Calendar#MONTH}. Add 1 when showing it as a number.
     */
    @ColumnInfo(name = "month")
    private int mMonth;

    /** {@code year} column: four-digit year, e.g. 2021. */
    @ColumnInfo(name = "year")
    private int mYear;


    /**
     * Creates a new row with a fresh random id, empty text, and defaults of 1 January 2021.
     * The group defaults to the month-folder sentinel, so callers creating a day entry must
     * call {@link #setGroup(UUID)} with the parent folder id.
     */
    public DiaryEntry() {
        mId = UUID.randomUUID();
        mText = "";
        mDesc = "";
        mGroup = FOLDER_GROUP;
        mDay = 1;
        mMonth = 0;
        mYear = 2021;
    }

    public void setText(String t){
        this.mText = t;
    }
    public String getText(){
        return this.mText;
    }

    /** Replaces the primary key. Only used by backup import to restore the original id. */
    public void setId(UUID id){
        this.mId = id;
    }
    public UUID getId(){
        return this.mId;
    }

    /** @param d parent month-folder id for a day entry, or {@link #FOLDER_GROUP} for a folder. */
    public void setGroup(UUID d){
        this.mGroup = d;
    }
    public UUID getGroup(){
        return this.mGroup;
    }

    public String getDesc() {
        return mDesc;
    }
    public void setDesc(String mDesc) {
        this.mDesc = mDesc;
    }

    public int getDay() {
        return mDay;
    }
    public void setDay(int mDay) {
        this.mDay = mDay;
    }

    /** @return 0-based month (0 = January). */
    public int getMonth() {
        return mMonth;
    }
    /** @param mMonth 0-based month (0 = January). */
    public void setMonth(int mMonth) {
        this.mMonth = mMonth;
    }

    public int getYear() {
        return mYear;
    }
    public void setYear(int mYear) {
        this.mYear = mYear;
    }
}
