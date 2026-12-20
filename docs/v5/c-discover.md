# v5.0 WP-C Discover: search, calendar, On this day, statistics

Branch `v5-discover`. Everything here reads through the phase-0 repository API
(`search`, `onThisDay`, `statsRows`, `getAllFolders`) and the phase-0 nav actions; no
database, DAO, nav graph or build changes.

## What was built

| Item | Where |
|---|---|
| Search screen | `SearchFragment`, `SearchViewModel`, `SearchSnippet`, `fragment_search.xml`, `item_search_result.xml` |
| Calendar screen | `CalendarFragment`, `CalendarViewModel`, `CalendarGrid`, `CalendarDaySheet`, `MonthYearPickerDialog`, `fragment_calendar.xml`, `item_calendar_day.xml`, `sheet_calendar_day.xml`, `item_calendar_day_entry.xml`, `dialog_month_year_picker.xml` |
| On this day | `MonthFragment` (`OnThisDayAdapter`), `item_on_this_day.xml`, `item_on_this_day_row.xml` |
| Statistics | `StatsFragment`, `DiaryStats`, `StreakCalculator`, `MonthBarChartView`, `fragment_stats.xml`, `item_stat_tile.xml`, `item_stat_mood.xml` |
| B8 | `MonthPickerSheet`: Create/Save disabled until the write finishes, re-enabled with an error if it fails |
| I5/I6 | `MonthFragment`: Delete month asks with `ConfirmDialogFragment`, deletes with `deleteFolderForUndo`, Snackbar **Undo** calls `restore` |
| I8 | `DateLabels` builds combined dates from skeletons through `DateLabels.PatternSource`; `AndroidDatePatterns` uses `DateFormat.getBestDateTimePattern` |
| Toolbar | `menu_month.xml`: Search, Calendar, Settings (icons), Statistics (overflow) |
| Resources | `strings_discover.xml`, `styles_discover.xml`, `dimens_discover.xml` (+ `values-land`), `integers_discover.xml` (+ `values-land`), icons `ic_search`, `ic_calendar_month`, `ic_bar_chart`, `ic_history`, `ic_star`, `bg_calendar_*` |

Tests: JVM `CalendarGridTest`, `StreakCalculatorTest`, `DiaryStatsTest`, `SearchSnippetTest`,
`DateLabelsTest` (updated); instrumented `DiscoverScreensTest`, `DateLabelsDeviceTest`.

## How it works

**Search.** The field searches ~250 ms after the last keystroke (at once with the keyboard's
search key). Query and filters (Favourites, Mood, Year) live in `SearchViewModel`'s
`SavedStateHandle`; a `switchMap` turns them into `DiaryRepository.search(...)`. With a blank
query and no filter the screen is idle ("Search your diary") instead of listing everything.
Each card shows the date (`DateLabels.mediumDate`), a star for favourites, the title (or
"Untitled") and a snippet. `SearchSnippet` finds the first case-insensitive match in the
300-character preview; if it is far in, the snippet starts a few words before it with "…". The
match (in the title and in the snippet) is highlighted with `colorPrimaryContainer` /
`colorOnPrimaryContainer` and bold. The Year chip lists the years that have entries (from
`statsRows`). The `query` nav argument (e.g. `#trip` from a tapped hashtag) pre-fills the field
once. The search field honours the "keyboard learning off" privacy setting
(`IME_FLAG_NO_PERSONALIZED_LEARNING`).

**Calendar.** `CalendarGrid` (pure Java) computes the blank cells, rows (4-6) and column order
for any month and any first day of the week; it also has the proleptic-Gregorian helpers
`epochDay`, `dayOfWeek`, `daysInMonth` used by the statistics. `CalendarFragment` draws the
grid with plain Views: weekday headers from `Calendar.getFirstDayOfWeek()`, days with entries in a
`colorPrimaryContainer` circle with a dot, today in a `colorPrimary` circle. Each cell's content
description is e.g. "Today, Sunday 20 December, 2 entries". ‹ › and "Today" change the month; the
title opens a month/year wheel dialog. The month shown is saved state. Entries of the month come
from `search(null, year filter)` narrowed to the month (one query gives both the marks and the
counts per day, which `entryDaysInMonth` alone can't). A day with one entry opens it; other days
open `CalendarDaySheet` (secure bottom sheet) with the day's entries and "Write an entry for this
day" (`addEntryAction` with `day`). If the diary has no folder for that month the sheet says so
and offers "Create March 2026 and write", which inserts the folder (button disabled while
writing) and opens the editor.

**On this day.** A card at the top of the home list (a `ConcatAdapter` header, so it scrolls with
the months) when `onThisDay(month, day, year)` has entries from earlier years: "1 year ago —
Title" rows (title, else the start of the text, else "Untitled"), up to three, then "Show n more"
/ "Show less" (state kept across rotation). Hidden when empty. It exists only in `MonthFragment`,
inside the unlocked app: no notification, widget or lock-screen surface.

**Statistics.** `StatsFragment` observes `statsRows()` (no text) and computes `DiaryStats`:
entries, approximate words, entries this year, favourites, current and longest streak
(`StreakCalculator`: consecutive days by entry date, duplicates count once, the current streak
survives until the end of the day after the last entry, future-dated entries don't extend it),
most active weekday, entries per month of this year (a small custom `MonthBarChartView`, theme
colours, current month in `colorTertiary`, full series in its content description) and a mood
breakdown when moods exist. Rows with impossible dates count in the totals only.

**Month delete with undo.** Rotation-safe `ConfirmDialogFragment` (payload = folder id and
title), then `deleteFolderForUndo`; the Snackbar's Undo puts the exact rows back with `restore`.
The message no longer says "can't be undone".

**Locale-aware dates.** `DateLabels` keeps its static API and stays pure Java. Combined labels
(`fullDate`, `mediumDate`, `shortDate`, `monthYear`, new `dayMonth`, `weekdayDayMonth`) ask a
`PatternSource` for the locale's pattern for a skeleton. On ART (`java.vm.name` = "Dalvik")
the default is `AndroidDatePatterns` (cached `DateFormat.getBestDateTimePattern`), on the JVM the
`FIXED` British-style patterns the app used before (so `DateLabelsTest` is unchanged and adds
tests with an injected source). A pattern that fails to format falls back to `FIXED`. Results:
en-US "Sunday, December 20, 2026", en-GB "Sunday 20 December 2026", de-DE
"Sonntag, 20. Dezember 2026". New: `shortWeekdayName`, `weekdayName`.

## README text (user-facing)

- **Search**: tap the magnifier on the home screen to search titles and text. Narrow it down to
  favourites, a mood or a year. Tapping a #tag in an entry searches for it.
- **Calendar**: the calendar icon shows a month at a glance; days you wrote on are marked. Tap a
  day to read its entries or to write one for that day.
- **On this day**: when you wrote on today's date in earlier years, a card at the top of the home
  screen takes you back to those entries.
- **Statistics** (menu ⋮ > Statistics): entries, words, your current and longest streak, your most
  active weekday, entries per month and your moods. Everything is computed on the device.
- Deleting a month can now be undone from the message at the bottom of the screen.
- Dates follow your phone's language and region (e.g. "December 20, 2026" in the US).

## ARCHITECTURE paragraphs

*Discover screens.* `SearchFragment`, `CalendarFragment` and `StatsFragment` are nav destinations
reached from the home toolbar (`openSearchAction`, `openCalendarAction`, `openStatsAction`). Their
UI state sits in small `SavedStateHandle` view models (`SearchViewModel`, `CalendarViewModel`)
that call `DiaryRepository` directly (`DiaryRepository.getInstance()`); `StatsFragment` uses the
shared `AppViewModel`. All logic worth testing is in pure classes with JVM tests: `CalendarGrid`
(month layout and date arithmetic), `StreakCalculator`, `DiaryStats`, `SearchSnippet` and
`DateLabels`. Search and statistics read projections (`EntryPreview`: 300-character preview;
`EntryStat`: no text), so a very long entry never makes a list or statistics query fail.

*Dates.* `DateLabels` formats every date in the UI. It is pure Java; combined formats come from a
`PatternSource` (Android's best pattern for a skeleton on the device, fixed patterns on the JVM),
so dates follow the user's locale without Android classes in the tests.

## Notes for integration

- Mood names used by the search filter and statistics are WP-C's own (`discover_mood_1..5`:
  Awful, Bad, Okay, Good, Great). If WP-B's mood picker uses other names or icons, align them
  (move one set into a shared file at integration).
- `MonthFragment` no longer uses `delete_month_message` (the "can't be undone" plural in
  `strings.xml`); it may be removed at integration if no other screen uses it.
- `entryDaysInMonth` is not used: the calendar needs per-day counts for its labels and the day tap,
  so it reads the month's previews once instead.
- The `SavedStateHandle` keys in `SearchViewModel` and `CalendarViewModel` are prefixed
  (`search_*`, `calendar_*`) on purpose: a fragment's handle is pre-filled with its nav arguments,
  so a key named `year`/`month` would read the argument's `-1` default as saved state.
- The calendar's "Write an entry for this day" passes `day` to `addEntryAction`; the editor must
  honour it (WP-B), otherwise the new entry is dated today.
- The home toolbar shows Search, Calendar and Settings as icons (`showAsAction="always"`). If more
  icons are added (e.g. a "Lock now" action), put them in the overflow or check a 360dp phone.
- Search highlights the first match in the 300-character preview; a match only further into the
  entry is found but its card shows the preview's start without a highlight.
