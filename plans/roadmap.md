# Roadmap

Created: 2026-12-22. The product grows from a small working core; each
sprint adds features on top of it. One sprint is about two weeks of
evenings. Full analysis (similar apps, architecture, Google Play notes):
the project's planning document.

## Status (2027-01-02)

Sprints 0 to 5 are done in code and released (0.1.0 to 0.10.1); the
sprint plans are in `plans/archive/`. On top of the plan: offline sync
through a folder on a NAS with no server, automatic copies, records
afterwards, charts over any period, the child's age beside the name.

Left before the app is finished:

- The permanent signing key (the owner makes it; the release workflow
  signs with it once the secrets are there), then one last reinstall.
- The server on the NAS over Tailscale (needs the owner's go-ahead).
- Checks on the real phones and the NAS, not only on emulators: two
  phones syncing through the server and through a NAS folder, the scale
  over Bluetooth, the widget, tile, notifications and reminders.

Later, on request: Wear OS, Home Assistant, push notifications, Google
Play; Material You dynamic colour (the app keeps its own bright palette).

## How we work

- CI first, then features; tests first for every feature (TDD): the test
  is written and fails in CI before the code that makes it pass.
- Every pull request runs the server tests, the Android tests on the JVM,
  and the E2E job: two emulators per Android version (9, 12, 15) against
  the server container. Sync between the two phones is tested there.
  Bluetooth (the scale) is replaced by a fake in tests.
- One feature, one branch, one pull request, squashed into `main` once
  CI is green.

## Product decisions

- Languages: English, Ukrainian, Russian, in the app and on the web, from
  the start; every user-facing string goes through resources.
- Android 9 (API 28) and newer, any vendor: 28 is also Health Connect's
  minimum. Main phones: Samsung Galaxy S22 Ultra and S26 Ultra, so the
  app explains how to exclude it from One UI battery optimisation and
  syncs through WorkManager.
- Themes: light, dark (its own setting), and inside the dark theme a
  separate "red night mode" checkbox that turns the screen red and dim
  for night feedings.
- Web dashboard: responsive, fits any browser window from a phone to a
  desktop. It also runs on an always-on iPad as a wall panel, so the
  dashboard has a glanceable full-screen layout (large "time since last
  feeding, sleep, diaper", live updates, no scrolling) and works when
  added to the Home Screen. CI checks the layout at phone, iPad portrait
  (768x1024), iPad landscape (1024x768) and desktop (1440x900) sizes.
- Web look: a clean, modern design in the same style as the app (Material 3
  colours and type), with the same light and dark themes and the red night
  mode, which matters most for a wall panel at night.

| Sprint | Goal | User stories (as a parent, I...) |
|---|---|---|
| 0. Skeleton | Repository, CI, NAS check | repository layout, CI jobs, `api/openapi.yaml`; an empty server builds for `linux/arm/v7` and runs in Container Station; NAS checked: `getconf PAGESIZE`, `free -m`, `docker info` |
| 1. MVP core | Recording and sync | start and stop breastfeeding with one tap and pick the side; record a bottle of breast milk or formula in ml; mark sleep and diapers; see how long since the last feeding, sleep and diaper; record offline and have it sent later; see the other phone's records; switch the dark theme and its red night mode on and off; keep a simple health log (rash and the like: type, time, note, temperature); every record belongs to a child profile (`child_id`), one child in the UI for now; data model from the start: household → users → children, each household sees only its own data; the server address is set in the app's Settings, never built in |
| 2. First build | In use at home | see the day's timeline and summary in a browser; record walks; edit and delete records; stop a timer started on the other phone; server on the NAS, Tailscale, nightly backup; keep the pediatricians' contacts and call, text or open Telegram with one tap; share the day's summary with the doctor; attach photos to any record, mark a photo as a problem and send problem photos to the doctor via Telegram (photos stored on the server as files, compressed on the phone) |
| 3. Convenience | Fast input | a reminder N hours after a feeding; the running timer in a notification; start timers from a home-screen widget and a Quick Settings tile |
| 4. Statistics | Charts | sleep and feeding charts by day and week in the app and on the web; weight, height, head circumference on WHO growth-standard percentile charts (by sex and age; check the tables' licence); weight straight from the Xiaomi Mi Body Composition Scale 2 over Bluetooth LE (the scale broadcasts its last measurement; protocol only, no GPL code from openScale or similar), including "adult holding the baby" minus "adult alone", manual entry as the fallback; a vaccination calendar (Ukraine's national schedule as the default, editable) with reminders; CSV/PDF export for the pediatrician |
| 5. More data | Wider tracking | several child profiles with a switcher in the app and on the web; pumping, solids, temperature, medicine; uk, ru, en; Material 3 polish with dynamic colour |
| Later | On request | Wear OS, Home Assistant, push notifications, Google Play |

## Definition of Done

- Every feature is one commit (Conventional Commits) and passes all CI jobs.
- Unit tests for new logic; an integration test for each new API endpoint;
  a migration test when the database schema changes.
- A Compose UI test for each new or changed screen.
- Checked on a real phone, and on the `linux/arm/v7` image when the server
  changed.
- README, `api/openapi.yaml` and the plan in `plans/` are up to date.
