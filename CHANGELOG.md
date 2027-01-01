# Changelog

All notable changes are listed here. The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/), versions follow
[Semantic Versioning](https://semver.org/). Entries come from the
Conventional Commits messages of each release.

## [Unreleased]

### Added

- App: the weight chart draws the WHO percentile lines P3, P15, P50, P85
  and P97 behind the child's weights over the chosen period, from birth,
  with a line under the chart that names them. They show when the child's
  sex and birth date are set (More → Children), from the same WHO tables
  as the percentiles on the growth card.

### Changed

- CI: a pull request that changes the release also builds the app the way
  a release with the permanent key will (assembleRelease signed with a
  throwaway key), checks the signature, the version and that the build is
  not debuggable, and keeps nothing of it.

## [0.10.1] - 2026-12-30

### Fixed

- App: a sleep, feeding or walk timer left running for more than a day
  can be stopped again. A record is at most a day long, so Stop used to
  refuse with "check the times: the end can't be before the start or in
  the future", and starting a new sleep failed the same way. Now Stop
  asks when it really ended (after the start, at most a day later and
  not in the future) and saves that time; nothing is deleted or ended
  by guess. The same in the app, the notification's Stop (its text says
  so), the widget and the Quick Settings tile. A refused end over a day
  now names that reason.

### Changed

- CI: the update check also restores the copy of the release five back
  (0.6.0 for 0.10.1).

## [0.10.0] - 2026-12-29

### Added

- App and web: the child's age in brackets beside the name, in years,
  months, weeks and days with the word forms of each language ("Anna (2 weeks 3 days)",
  "(1 год 2 месяца)"), counted from the birth date in the local day: in
  the app's title bar on every tab and in More → Children, on the widget,
  and on the web dashboard. A month is full on the same day of a later
  month, or on its last day when that month is shorter; born on February
  29, a year on February 28 of a common year. Without a birth date only
  the name shows.

### Changed

- CI: a stalled apt download for the web job's browsers is dropped after
  30 seconds and fetched again. The update check now also restores the
  automatic copies of the releases three and four back (0.7.0 and 0.6.0
  for this version), and a pull request that changes VERSION builds the
  release files as a dry run.

## [0.9.0] - 2026-12-27

### Added

- App: two phones can exchange records and photos through a shared folder
  on a NAS, with no server: More → Account → Folder on a NAS, or on the
  first screen. The address is `//nas/share/babylog` for a network folder
  (SMB) or an https address for WebDAV. The first phone makes a code; the
  other phone joins with it, and the records of both become one. Everything
  in the folder is encrypted with a key made from the code.

### Changed

- App: the records are kept and synced by
  [offline-sync](https://github.com/vetalguru/offline-sync), the library
  moneylog uses too. The first start brings everything over, deleted
  records too, with the times and phones they had, and checks it; if a
  record were to differ, nothing would change. Copies in files stay the
  same and go both ways. The sync with the server is the same for the
  server. A change made while the phone's clock is behind still replaces
  what it was made from.
- App: signing out and in again sends everything once more, so a server
  that was set up anew gets all the records.
- CI: the update check also puts this build over the old one with the same
  key, as updates will go once there is a release key; the two emulators
  also sync through a folder on a WebDAV server.

## [0.8.0] - 2026-12-26

### Added

- App: Formula in the feeding menu: pick 15, 20, 30, 50, 100 or 200 ml in
  one tap, or type any other amount. The same chips are in the bottle
  dialog and when a bottle record is edited.

### Changed

- App: the home screen widget is big, bright buttons now, each in its
  record's colour with an icon: Left and Right start, switch or stop a
  breast feeding (the side to offer next is in full colour, the other pale,
  the running side reads Stop), Formula asks how many millilitres in a small
  window over the home screen, the sleep button starts or ends sleep, Wet
  and Dirty record a diaper. Beside the child's name, only while one runs,
  the feeding or the sleep with its time counting on its own. The summary
  of the last times stays in the app. The rows share the widget's height,
  so the buttons grow with it; it takes 3x3 cells by default.
- CI: the update check restores the automatic copy of 0.7.0 (Android 9
  and 15) and of 0.6.0 (Android 15) with a bottle of formula and a fever
  with its temperature too, and requires every record, amount,
  temperature and photo to come through exactly.

## [0.7.0] - 2026-12-25

### Added

- App: every field of a pumping, a medicine, a vaccination and a growth
  measurement can be fixed in the edit dialog, not only its time. A dose
  from the vaccination plan opens the vaccine form with the date to move
  ("Mark as given"), for the first ones given in the maternity hospital.
  Health → Growth lists all measurements and Health → Medicine the
  medicines given, each opening for a fix. A refused record says in the
  person's language what it takes, not the rule's English text. The first
  timer asks for notifications (Android 13+), so it shows with a Stop
  button; without them the Now tab says so.
- App: real charts on the Charts tab, for one period picked on top (week,
  month, 3 months, year, all): feedings and sleep a day as bars, diapers
  as wet and dirty, weight and temperature as points over time, and the
  rhythm of the last days, 24 hours a row. A tap on a bar or a point says
  its day and value. Over 3 months a bar is a week and over a year a month,
  as a day's average. The charts start at the later of the birth date and
  the first record, so the first days already show and no day before
  shows as zero; an empty chart says what to record. They replace the
  table of the week and the rows of sleep.
- Temperature as a record of its own: a Temperature tile on the Now tab
  with the last value, a dialog that starts at the last value (or 36.6)
  with steps of 0.1 and 1 °C and the time, and "Temperature" in "Add a
  record I forgot". Health → Temperature shows the last one, a chart over
  7 days, 30 days or all time with the 37.5 and 38.0 lines, and the latest
  five. Up to 37.4 °C reads as normal, 37.5 to 37.9 as raised, from 38.0
  as high. The day report and the doctor's report list the temperatures;
  older health notes with a temperature count too. The web dashboard
  shows the measurements and the day's highest, in three languages. On the
  wire it is a health record of kind "temperature" with temperature_c
  (required there).
- Release: with the secrets `BABYLOG_KEYSTORE_BASE64`,
  `BABYLOG_KEYSTORE_PASSWORD` and `BABYLOG_KEY_ALIAS` (named like
  moneylog's) the app is built as `babylog-X.Y.Z.apk`, signed with the
  permanent key, so later versions install over it. Without them it stays
  `babylog-X.Y.Z-debug.apk`. The release notes say which way to update.
- App: the language in More → Look: as on the phone, Русский, Українська
  or English. It applies at once, also on Android before 13 (the widget,
  notifications and reminders too); on 13 and later it is the same choice
  as in the phone's per-app language settings.

### Fixed

- App: the automatic copy was made with the wrong file type, so the phone's
  file provider named it "….json.gz.json". Loading worked, but those copies
  were never cleared and a new one was written each time even with nothing
  changed. New copies keep their name; copies already renamed are read the
  same and cleared by the usual rules (the newest ones and one a month stay).

- App, for a newborn without a server: the welcome and tips no longer talk
  about a second phone; More no longer says photos to Telegram need a
  server; a missing photo says to load the copy, not to wait for a sync; the
  hand-made copy says it has no photos. The doctor's report averages over
  the days since the first record, not always 7. Save is off in the bottle
  and growth dialogs until there is a number. The birth date has a
  calendar. The Diary stops at the birth date. The widget shows the day of a
  record that isn't today's. A change from the widget, the sleep tile or a
  timer's notification starts the automatic copy too. The feeding reminder
  also offers 1 h 30 min. The Now screen loads once at a time, so a switch
  of child or chart period never shows an older load.
- CI: each pull request installs the app over the two previous releases on
  an emulator (Android 9 and 15) and checks that every record, the photo
  and the old copies are still there.

## [0.6.0] - 2026-12-25

### Added

- App: records entered afterwards. "Add a record I forgot" on the Now tab
  and "Add a record" in the Diary for the day shown: when (Android's date
  and time pickers), then any kind: breast with start and end, bottle,
  solid food, pumping, sleep, walk, diaper, health note, medicine, vaccine,
  growth. "5, 10, 20, 30, 60 min ago" moves a new record back in one tap.
- App: a timer stopped by mistake continues from the edit dialog (within
  12 hours), and a timer left running gets an end in the past.
- CI: pictures of the main screens and dialogs drawn on Robolectric, kept
  as the android-screenshots artifact.
- App: the automatic copies reach back for years: each phone keeps its
  newest 10, the newest of each of the last 30 days and the newest of each
  month for good. The copy with the most records always stays, and a sharp
  drop in records shows on the Now tab and in More → Data.

### Changed

- App: the edit dialog takes dates and times from Android's pickers instead
  of 1 and 5 minute steps, so a record can move to another day and a sleep
  can end after midnight. An end before the start or a time in the future
  can't be saved; an overlap with a record of the same kind is a warning.
- App: automatic copies are gzip-compressed (`.json.gz`, the record count
  in the name); "Load a copy" reads both kinds. A copy over 8 MB of JSON
  is written 10 minutes after the first change.
- App: the Now tab and the widget read only the newest 500 feedings and
  count waiting records in the database, and the whole-history chart finds
  each day's records by index, so years of records stay quick.

## [0.5.0] - 2026-12-25

### Added

- App: an automatic copy of the data. Pick a folder once (it stays after
  the app is removed); the app writes the copy a minute after a change,
  at start and every 6 hours, as a new file each time, keeping each
  phone's newest 10. Photo files go next to it in photos/. A failed copy
  shows on the Now tab and in More → Data.
- App: after "Start without a server" the app asks where to keep the
  copies and offers to load the newest copy in that folder, so a new
  install or an update takes a couple of taps.

### Changed

- App: the copy of the data now carries the photo records too; the file
  format stays version 1, so a copy saved by 0.4.0 still loads.

## [0.4.0] - 2026-12-25

### Added

- App: works without a server. The first screen offers "Only on this
  phone"; everything works on the phone alone except sync with a second
  phone, the web dashboard, Telegram and server backups. A server can be
  connected later in More, and the records made so far go to it.
- App: a copy of the data in a file, in More → Data: save children,
  records and contacts to JSON and load them back, merged with what is on
  the phone by the same rule as sync.
- App: merge two children (More → Children), for the same baby added on
  this phone and found on the server after connecting it.

## [0.3.0] - 2026-12-24

### Added

- App: a first run in three steps, what the app is for, the child (name,
  birth date, girl or boy), and three tips; then the tabs.
- App: girl or boy for each child, when adding one and later in More, so
  the WHO percentiles and the vaccination plan can show; the child's
  details can be changed in More.
- App: hints where there is nothing yet, on Charts, Growth and the
  vaccination plan, saying what will appear and what it needs.
- App: the Diary steps back through earlier days (and forward to today),
  each record with its colour. Health has four parts to pick: growth,
  vaccinations, medicine (with its reminders) and the doctor (the PDF
  report and contacts). More groups children, reminders, look and account
  under small headings.
- App: the Now tab as big coloured tiles for feeding, sleep, diapers and
  walks with the time since each; a tap starts or stops sleep and walks,
  and asks which feeding or what was in the diaper. A running timer shows
  as a banner in its colour with a Stop button. Today is a 24-hour strip
  coloured by what happened, with the totals under it, and the next
  vaccination is one line that opens Health.
- App: five tabs at the bottom, Now, Diary, Charts, Health and More, so
  each screen holds one thing: the time since and the buttons that record;
  the day's records; the charts; growth, vaccinations and the report for
  the doctor; contacts, children, reminders and settings.
- App: a colour for each kind of record, feeding coral, sleep violet,
  diapers amber, walks green, health pink and growth teal, on the buttons
  and the time-since cards; softer in the dark theme and only reds in red
  night.
- App and dashboard: the sleep and feedings chart has a period to pick,
  a week (a row a day), 4 or 8 weeks, 3 or 6 months, a year, or the whole
  history from the birth date (from the first record without one). Long
  periods add up a week or more a row, 13 rows at most. 8 weeks stays the
  default and the choice is kept on each phone and in each browser.
- App: a quiet notification for each running timer (feeding, sleep, walk),
  from either phone, counting up with a Stop button.
- App: a Quick Settings tile that starts or ends sleep, on while the child
  sleeps.
- App and dashboard: the last eight weeks as a chart, average hours of
  sleep a day as bars on a 24-hour scale and average feedings a day, next
  to the last seven days.
- Server tests for failures: every store call on a broken database, a sync
  that fails at any step rolls back whole, password change and sign-out
  failures keep the old state, backup errors and restoring a copy.
- Pumping: a new moment type `pumping` with the amount in ml (1 to 500)
  and optionally the breast; a Pumping button and dialog in the app, the
  day's pumped total in the app, the day report and on the dashboard.
- Solid food: a Solid food button, and a solid feeding can say what it was
  (`food`, 1 to 64 characters); the app offers the last food again. API
  0.10.0, shared vectors 31 valid / 89 invalid; the CSV gains a `food`
  column.
- App: plain `http://` to a home-network address (a private IPv4 address,
  a one-word host like `nas`, or a `.local`, `.lan` or `.home.arpa` name),
  so the phones can reach the NAS directly without Tailscale. Every other
  address still needs HTTPS.
- App: percentiles of weight, length and head circumference on the WHO
  Child Growth Standards (LMS method; restricted z-score for weight beyond
  ±3 SD), next to the latest values, for a child with sex and birth date.
  The WHO's tables live in `third_party/who-growth` under their own licence (not
  MIT) and are bundled into the app when present.
- App: vaccination plan by Ukraine's calendar (MOZ order 595 as worded
  from 1 January 2026 by orders 396 and 1722): the doses due now and the
  next one with its date, "Given today" to record one, and a reminder at
  10:00 when a dose comes due (once per dose, can be turned off). Sources
  in `docs/vaccine-calendar.md`.
- App: "PDF for the doctor": an A4 report to share, with the child's age,
  growth, the last week on average, health notes and medicines of the last
  30 days, the vaccinations given and those due by the calendar.
- App: weigh the baby on a Xiaomi Mi Body Composition Scale 2: the
  adult alone, then holding the baby, and the difference goes into the
  growth record. The phone only listens to the scale's Bluetooth
  announcements (no pairing, no location); typing the weight still works.

### Changed

- App: the light and dark themes use the app's own violet colours on every
  phone instead of the wallpaper's.
- Dashboard: the app's own colours, violet on a lilac background with
  white cards, and the same colour for each kind of record as on the phone;
  the time-since cards are tinted with it (only reds in red night).
- CI: coverage floors raised to the current level, Go 81% and Kotlin 78%,
  so coverage can't slip.

### Fixed

- Server: a database error that isn't SQLite's own (a closed handle, a
  cancelled request) no longer crashes adding a user or reports a device
  sign-in as saved when it wasn't.

## [0.2.0] - 2026-12-23

### Added

- Widget: which breast to offer next, after the last feeding's time
  ("Feeding: 17:00 · next: right").
- App: a daily medicine reminder, off or at 09:00, 12:00, 18:00 or 21:00:
  once a day, when the child has had a medicine before and none is
  recorded today by either phone (for daily drops such as vitamin D).
- Server: `babylog users` lists the users with their signed-in devices
  and when one was last used; `babylog passwd [-sign-out] LOGIN` sets a
  new password (read from stdin) and can sign out every device.
- Medicine records (a moment): the name, the amount as written ("1
  drop", "2.5 ml") and a note; the app's dialog starts with the last
  medicine's name, for daily drops. API 0.9.0; the day report, the
  dashboard and the CSV (a new "amount" column).
- Stool colour on a dirty diaper: eight chips in the app's edit dialog,
  shown in the record's text in the app and on the dashboard. White,
  gray, red and black add "worth showing to the pediatrician" (for black:
  expected only in the first days after birth), as the AAP's
  healthychildren.org advises.
- Web: "Download records (CSV)" in the settings: every record of the
  shown child, oldest first, in local time, one column per detail;
  UTF-8 with a byte-order mark for Excel; text that a spreadsheet would
  run as a formula is defused.
- App: the last seven days on the main screen: sleep, feedings and
  diapers a day, today last.
- Web: the last seven days, a column a day: hours of sleep as a bar on a
  24-hour scale and the number of feedings (not on the wall panel).
- Which breast next: after a breast feeding on one side, the feeding card
  in the app and on the dashboard shows the other side (nothing after
  "both" or before the first breast feeding; bottles do not count).
- Vaccination history: a card in the app and a section on the dashboard
  with every vaccination given, newest first (a tap in the app opens the
  record).
- App: a growth card on the main screen with the latest weight, length
  and head size, each with the day it was measured.
- Web: photos on their records in the day's list (a red frame for a
  problem photo); a tap opens it large with the note, Escape or a tap
  closes it. Files are fetched with the sign-in token and kept as blob
  URLs (the page's CSP now allows img-src blob:).
- Web: a growth card with the latest weight, length and head size (each
  with its date) and a line of the weight over time; left out of the wall
  panel so the panel still fits one screen.
- Vaccinations: a "vaccine" record (a moment) with the vaccine's name as on
  the record card, the dose number if known (1 to 10) and a note. API
  0.7.0; the app ("Vaccine" button and dialog), day report and wall panel.
  No built-in national schedule yet.
- Growth records: weight in grams, length and head circumference (typed
  in centimetres, stored in millimetres), at least one of them; a new
  record type "growth" (a moment, like diaper and health). Server rules,
  API 0.6.0, the app ("Growth" button and dialog, in the day report) and
  the wall panel. Database schema 4: the events table is rebuilt and its
  list of types is left to the rules, so later types need no migration. No percentile charts yet.
- App: more than one child. "Add another child" on the main screen, and
  a chip per child at the top; each phone remembers the child it shows,
  and the widget and the feeding reminder follow it.
- App: a feeding reminder, off or 2 to 4 hours after the last feeding
  began, once per feeding; it follows the records of both phones.
- App: a home screen widget with the last feeding, sleep and diaper (as
  times of day, so it is never out of date), a running sleep that counts
  up, and two buttons: a wet diaper, and start or end sleep. Updated after
  every change and every sync; light and dark.
- App: photos of a record (a rash, a diaper) from the camera or the
  gallery, stored at 2048 px without EXIF data; a photo can be marked as a
  problem with a note and sent in Telegram. Both phones get the photo: the
  record syncs, then the file goes up and the other phone fetches it.
  Database version 3. E2E: phone B sends a photo, phone A gets the file.
- Deploy, option A for the phones: Tailscale in a container next to
  babylog, HTTPS on `babylog.<tailnet>.ts.net` (`deploy/tailscale`); CI
  starts it with the same limits.
- Deploy, option B: Tailscale on the OpenWrt router as a subnet router
  for the NAS only (`deploy/openwrt`), and a comparison of both options.
- CI: test levels in their own jobs (unit, integration, system, E2E);
  coverage gates (Go 75% of statements, Kotlin 60% of lines, with
  reports); golangci-lint, ktlint and detekt. The code is formatted and
  passes them.
- A tag `vX.Y.Z` makes a GitHub release with the server for the NAS, its
  container image and the app.
- Server: photos attached to records. The record syncs like the others,
  with a problem flag and a note; the JPEG goes up and down at
  `/api/v1/photos/{id}/file` (at most 8 MiB, checked against its SHA-256)
  and is kept in `$BABYLOG_DATA/photos`. API contract 0.5.0.
- Server: nightly backup of the database (`BABYLOG_BACKUP_TIME`, keeps
  the newest 14 copies) and `babylog backup` for a copy on demand.
- Web dashboard served by the server: time since the last feeding, sleep
  and diaper, running timers, today's timeline and totals; en/uk/ru;
  light, dark and red night themes; a wall panel mode for an always-on
  tablet; checked in Chromium and WebKit at phone, iPad and desktop sizes.
- App: today's totals and records on the "now" screen; a tap opens a
  record to move its times, change its details or delete it, including
  records made on the other phone.
- E2E: a timer started on one phone is stopped on the other, and the
  first phone sees it stopped.
- `deploy/compose.yaml` and notes for the NAS: read-only container
  without capabilities, 256 MB limit, nightly backups, Tailscale options;
  CI starts it with the compose file and checks it.
- Contacts: the pediatrician and other doctors, shared by the household
  and synced like the records; one tap to call (the dialer opens with the
  number), send an SMS or open the chat in Telegram. API 0.4.0: `contacts`
  in sync (optional in requests, so older apps keep working).
- App: share the day as text (totals, health notes, every record) to the
  doctor from any messenger.

### Changed

- CI: higher coverage gates, Go 80% of statements (now 81.3%) and Kotlin
  70% of lines (now 74.0%), so coverage cannot quietly slide back.

### Fixed

- App: editing a growth or vaccine record showed a start and an end and
  could not be saved after moving the time; they are moments now, like a
  diaper.

### Security

- Sign-in: after ten wrong passwords for one login within 15 minutes, the
  server refuses that login with 429 (and Retry-After) until the oldest
  of them is 15 minutes old; unknown logins count the same. The app and
  the dashboard say so. API 0.8.0.

## [0.1.0] - 2026-12-22

The MVP core (Sprint 1): two phones record and see each other's records
through the server, offline too.

### Added

- Repository skeleton: server, Android app, API contract, CI.
- Server: SQLite storage with numbered migrations.
- Server: users and households, sign-in with one token per device
  (`POST /api/v1/auth/login`), and the `babylog adduser` command.
- Server: rules every event must meet (types, times, payloads), with
  the wrong field named.
- Server: `POST /api/v1/sync` pushes a phone's changes and pulls the
  household's newer records; later change wins, ties by device, deletes
  sync as changes, households never see each other's data.
- Server and app share one set of validation test vectors
  (`api/testdata/validation.json`), so both accept and reject the same
  records.
- App: records are kept on the phone (Room) first and sent later, so
  recording works without a network.
- App: sign-in with the server address, login and password; the address
  is set by the user, release builds accept HTTPS only.
- App: the "now" screen: start and stop breastfeeding (with the side),
  sleep and walks with one tap; record a bottle (breast milk or formula,
  in ml), a diaper and a health note; see how long ago the last feeding,
  sleep and diaper were.
- App: theme setting (system, light, dark) and a red night mode inside the
  dark theme.
- App: background sync every 15 minutes on a network, and right after a
  record is made.
- E2E: two emulators record offline and each sees the other's records,
  on Android 9, 12 and 15.

[Unreleased]: https://github.com/vetalguru/babylog/compare/v0.10.1...HEAD
[0.10.1]: https://github.com/vetalguru/babylog/compare/v0.10.0...v0.10.1
[0.10.0]: https://github.com/vetalguru/babylog/compare/v0.9.0...v0.10.0
[0.9.0]: https://github.com/vetalguru/babylog/compare/v0.8.0...v0.9.0
[0.8.0]: https://github.com/vetalguru/babylog/compare/v0.7.0...v0.8.0
[0.7.0]: https://github.com/vetalguru/babylog/compare/v0.6.0...v0.7.0
[0.6.0]: https://github.com/vetalguru/babylog/compare/v0.5.0...v0.6.0
[0.5.0]: https://github.com/vetalguru/babylog/compare/v0.4.0...v0.5.0
[0.4.0]: https://github.com/vetalguru/babylog/compare/v0.3.0...v0.4.0
[0.3.0]: https://github.com/vetalguru/babylog/compare/v0.2.0...v0.3.0
[0.2.0]: https://github.com/vetalguru/babylog/compare/v0.1.0...v0.2.0
[0.1.0]: https://github.com/vetalguru/babylog/releases/tag/v0.1.0
