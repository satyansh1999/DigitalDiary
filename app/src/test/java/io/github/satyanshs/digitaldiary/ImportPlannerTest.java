package io.github.satyanshs.digitaldiary;

import static io.github.satyanshs.digitaldiary.DiaryEntry.FOLDER_GROUP;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Local tests for {@link ImportPlanner}: month merging (B3) and orphans (B6). */
public class ImportPlannerTest {

  private static final long NOW = 1_234_567L;

  private static DiaryEntry folder(int month, int year) {
    DiaryEntry f = new DiaryEntry();
    f.setMonth(month);
    f.setYear(year);
    return f;
  }

  private static DiaryEntry entry(DiaryEntry folder, int day) {
    return entry(folder.getId(), day, folder.getMonth(), folder.getYear());
  }

  private static DiaryEntry entry(UUID group, int day, int month, int year) {
    DiaryEntry e = new DiaryEntry();
    e.setGroup(group);
    e.setDay(day);
    e.setMonth(month);
    e.setYear(year);
    e.setDesc("t" + day);
    e.setText("x");
    return e;
  }

  private static Set<UUID> ids(DiaryEntry... rows) {
    Set<UUID> s = new HashSet<>();
    for (DiaryEntry r : rows) s.add(r.getId());
    return s;
  }

  private static List<DiaryEntry> folders(List<DiaryEntry> rows) {
    List<DiaryEntry> out = new ArrayList<>();
    for (DiaryEntry r : rows) if (r.isFolder()) out.add(r);
    return out;
  }

  private static List<DiaryEntry> entries(List<DiaryEntry> rows) {
    List<DiaryEntry> out = new ArrayList<>();
    for (DiaryEntry r : rows) if (!r.isFolder()) out.add(r);
    return out;
  }

  @Test
  public void emptyDiary_importsEverythingAsIs() {
    DiaryEntry jan = folder(0, 2021);
    DiaryEntry a = entry(jan, 3);
    DiaryEntry b = entry(jan, 1);

    ImportPlanner.Plan plan = ImportPlanner.plan(Arrays.asList(a, jan, b),
        Collections.emptyList(), Collections.emptySet(), NOW);

    assertEquals(3, plan.rows.size());
    assertEquals(jan.getId(), plan.rows.get(0).getId()); // folders first
    assertEquals(a.getId(), plan.rows.get(1).getId());   // then entries in file order
    assertEquals(b.getId(), plan.rows.get(2).getId());
    assertEquals(jan.getId(), plan.rows.get(1).getGroup());
    assertEquals(2, plan.entriesAdded);
    assertEquals(0, plan.entriesPresent);
    assertEquals(0, plan.monthsMerged);
    assertEquals(1, plan.monthsCreated);
  }

  @Test
  public void sameMonthAsExistingFolder_isMergedIntoIt() {
    DiaryEntry mine = folder(5, 2022);
    DiaryEntry theirs = folder(5, 2022);
    DiaryEntry e1 = entry(theirs, 10);
    DiaryEntry e2 = entry(theirs, 11);

    ImportPlanner.Plan plan = ImportPlanner.plan(Arrays.asList(theirs, e1, e2),
        Collections.singletonList(mine), ids(mine), NOW);

    assertTrue(folders(plan.rows).isEmpty());
    assertEquals(2, plan.rows.size());
    for (DiaryEntry e : plan.rows) assertEquals(mine.getId(), e.getGroup());
    assertEquals(2, plan.entriesAdded);
    assertEquals(1, plan.monthsMerged);
    assertEquals(0, plan.monthsCreated);
    // The input rows are not modified.
    assertEquals(theirs.getId(), e1.getGroup());
  }

  @Test
  public void reimportOfTheSameBackup_addsNothing() {
    DiaryEntry jan = folder(0, 2021);
    DiaryEntry a = entry(jan, 1);

    ImportPlanner.Plan plan = ImportPlanner.plan(Arrays.asList(jan, a),
        Collections.singletonList(jan), ids(jan, a), NOW);

    assertTrue(plan.rows.isEmpty());
    assertEquals(0, plan.entriesAdded);
    assertEquals(1, plan.entriesPresent);
    assertEquals(0, plan.monthsMerged);
    assertEquals(0, plan.monthsCreated);
  }

  @Test
  public void reimportAfterMerge_reportsNoMergedMonth() {
    // First import merged "theirs" into "mine"; its entries now exist under "mine".
    DiaryEntry mine = folder(5, 2022);
    DiaryEntry theirs = folder(5, 2022);
    DiaryEntry e1 = entry(theirs, 10);

    ImportPlanner.Plan plan = ImportPlanner.plan(Arrays.asList(theirs, e1),
        Collections.singletonList(mine), ids(mine, e1), NOW);

    assertTrue(plan.rows.isEmpty());
    assertEquals(0, plan.entriesAdded);
    assertEquals(1, plan.entriesPresent);
    assertEquals(0, plan.monthsMerged);
  }

  @Test
  public void sameFolderAlreadyPresent_newEntriesGoIntoIt() {
    DiaryEntry jan = folder(0, 2021);
    DiaryEntry old = entry(jan, 1);
    DiaryEntry fresh = entry(jan, 2);

    ImportPlanner.Plan plan = ImportPlanner.plan(Arrays.asList(jan, old, fresh),
        Collections.singletonList(jan), ids(jan, old), NOW);

    assertEquals(1, plan.rows.size());
    assertEquals(fresh.getId(), plan.rows.get(0).getId());
    assertEquals(jan.getId(), plan.rows.get(0).getGroup());
    assertEquals(1, plan.entriesAdded);
    assertEquals(1, plan.entriesPresent);
  }

  @Test
  public void duplicateMonthsInsideTheFile_areMerged() {
    DiaryEntry a = folder(2, 2020);
    DiaryEntry b = folder(2, 2020);
    DiaryEntry ea = entry(a, 1);
    DiaryEntry eb = entry(b, 2);

    ImportPlanner.Plan plan = ImportPlanner.plan(Arrays.asList(a, b, ea, eb),
        Collections.emptyList(), Collections.emptySet(), NOW);

    assertEquals(1, folders(plan.rows).size());
    assertEquals(a.getId(), folders(plan.rows).get(0).getId());
    for (DiaryEntry e : entries(plan.rows)) assertEquals(a.getId(), e.getGroup());
    assertEquals(1, plan.monthsMerged);
    assertEquals(1, plan.monthsCreated);
  }

  @Test
  public void sameMonthDifferentYear_isNotMerged() {
    DiaryEntry mine = folder(0, 2021);
    DiaryEntry theirs = folder(0, 2022);
    DiaryEntry e = entry(theirs, 1);

    ImportPlanner.Plan plan = ImportPlanner.plan(Arrays.asList(theirs, e),
        Collections.singletonList(mine), ids(mine), NOW);

    assertEquals(theirs.getId(), plan.rows.get(0).getId());
    assertEquals(theirs.getId(), plan.rows.get(1).getGroup());
    assertEquals(0, plan.monthsMerged);
  }

  @Test
  public void existingDuplicateMonths_pickTheSmallestIdStably() {
    DiaryEntry x = folder(4, 2020);
    x.setId(UUID.fromString("00000000-0000-0000-0000-00000000000b"));
    DiaryEntry y = folder(4, 2020);
    y.setId(UUID.fromString("00000000-0000-0000-0000-00000000000a"));
    DiaryEntry theirs = folder(4, 2020);
    DiaryEntry e = entry(theirs, 9);

    ImportPlanner.Plan plan = ImportPlanner.plan(Arrays.asList(theirs, e),
        Arrays.asList(x, y), ids(x, y), NOW);

    assertEquals(y.getId(), plan.rows.get(0).getGroup());
  }

  @Test
  public void orphan_goesIntoExistingFolderOfItsMonth() {
    DiaryEntry mine = folder(7, 2019);
    DiaryEntry orphan = entry(UUID.randomUUID(), 15, 7, 2019);

    ImportPlanner.Plan plan = ImportPlanner.plan(Collections.singletonList(orphan),
        Collections.singletonList(mine), ids(mine), NOW);

    assertEquals(1, plan.rows.size());
    assertEquals(mine.getId(), plan.rows.get(0).getGroup());
    assertEquals(0, plan.monthsCreated);
  }

  @Test
  public void orphans_getOneNewFolderPerMonth() {
    DiaryEntry o1 = entry(UUID.randomUUID(), 1, 7, 2019);
    DiaryEntry o2 = entry(UUID.randomUUID(), 2, 7, 2019);
    DiaryEntry o3 = entry(UUID.randomUUID(), 2, 8, 2019);

    ImportPlanner.Plan plan = ImportPlanner.plan(Arrays.asList(o1, o2, o3),
        Collections.emptyList(), Collections.emptySet(), NOW);

    List<DiaryEntry> f = folders(plan.rows);
    assertEquals(2, f.size());
    assertEquals(2, plan.monthsCreated);
    assertEquals(7, f.get(0).getMonth());
    assertEquals(2019, f.get(0).getYear());
    assertEquals(NOW, f.get(0).getCreatedAt());
    List<DiaryEntry> e = entries(plan.rows);
    assertEquals(f.get(0).getId(), e.get(0).getGroup());
    assertEquals(f.get(0).getId(), e.get(1).getGroup());
    assertEquals(f.get(1).getId(), e.get(2).getGroup());
    assertEquals(3, plan.entriesAdded);
  }

  @Test
  public void orphan_usesAFolderFromTheFileForItsMonth() {
    DiaryEntry theirs = folder(1, 2018);
    DiaryEntry orphan = entry(UUID.randomUUID(), 3, 1, 2018);

    ImportPlanner.Plan plan = ImportPlanner.plan(Arrays.asList(orphan, theirs),
        Collections.emptyList(), Collections.emptySet(), NOW);

    assertEquals(1, folders(plan.rows).size());
    assertEquals(theirs.getId(), entries(plan.rows).get(0).getGroup());
  }

  @Test
  public void entryPointingAtAnotherEntry_isTreatedAsOrphan() {
    DiaryEntry jan = folder(0, 2021);
    DiaryEntry a = entry(jan, 1);
    DiaryEntry bad = entry(a.getId(), 2, 0, 2021);

    ImportPlanner.Plan plan = ImportPlanner.plan(Arrays.asList(jan, a, bad),
        Collections.emptyList(), Collections.emptySet(), NOW);

    assertEquals(jan.getId(), entries(plan.rows).get(1).getGroup());
  }

  @Test
  public void folderIdTakenByAnEntry_isNotOverwritten() {
    DiaryEntry mine = folder(0, 2021);
    DiaryEntry myEntry = entry(mine, 5);
    DiaryEntry theirs = folder(3, 2021);
    theirs.setId(myEntry.getId()); // id clash with an existing day entry
    DiaryEntry e = entry(theirs, 1);

    ImportPlanner.Plan plan = ImportPlanner.plan(Arrays.asList(theirs, e),
        Collections.singletonList(mine), ids(mine, myEntry), NOW);

    List<DiaryEntry> f = folders(plan.rows);
    assertEquals(1, f.size());
    assertNotEquals(myEntry.getId(), f.get(0).getId());
    assertEquals(3, f.get(0).getMonth());
    assertEquals(f.get(0).getId(), entries(plan.rows).get(0).getGroup());
  }

  @Test
  public void duplicateEntryIdsInFile_countOnce() {
    DiaryEntry jan = folder(0, 2021);
    DiaryEntry a = entry(jan, 1);

    ImportPlanner.Plan plan = ImportPlanner.plan(Arrays.asList(jan, a, a),
        Collections.emptyList(), Collections.emptySet(), NOW);

    assertEquals(2, plan.rows.size());
    assertEquals(1, plan.entriesAdded);
    assertEquals(1, plan.entriesPresent);
  }

  @Test
  public void folderSentinelIsNeverAnEntryTarget() {
    DiaryEntry e = entry(FOLDER_GROUP, 1, 0, 2021);
    // A FOLDER_GROUP row is a folder by definition; it is imported as a folder.
    ImportPlanner.Plan plan = ImportPlanner.plan(Collections.singletonList(e),
        Collections.emptyList(), Collections.emptySet(), NOW);
    assertEquals(1, folders(plan.rows).size());
    assertEquals(0, plan.entriesAdded);
  }
}
