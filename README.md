# babylog

[![CI](https://github.com/vetalguru/babylog/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/vetalguru/babylog/actions/workflows/ci.yml)

Baby tracker for two parents: feeding, sleep, diapers and walks, recorded on
two Android phones and kept in sync through a small self-hosted server that
also serves a web page with statistics.

- **Server**: Go, SQLite, one static binary with the web UI built in; a
  container image for `linux/arm/v7` (QNAP TS-431P) and `linux/amd64`.
- **App**: Kotlin, Jetpack Compose, Material 3; offline first, syncs later.
- **Access from outside home**: through a VPN (Tailscale), no open ports.

Status: Sprint 2, in daily use at home soon. Plan and backlog:
[`plans/`](plans/); what changed: [`CHANGELOG.md`](CHANGELOG.md); a guide
for the parents, in Russian: [`docs/guide.ru.md`](docs/guide.ru.md).

## What it does

- **Records**: breast (left, right, both, with a timer), bottle and
  formula, solids, sleep and walks (timers that either phone can stop),
  diapers with stool colour, health notes with temperature, growth
  (weight, length, head), vaccinations and medicines.
- **Two phones, one history**: offline first; each phone syncs with the
  server and sees the other's records, photos and contacts. Or with no
  server at all: through a shared folder on a NAS, encrypted.
- **Records afterwards**: a forgotten record goes in from the Now tab or
  the Diary, for any day and any kind, with Android's date and time
  pickers; "20 min ago" in one tap. Times are changed the same way.
- **No server needed to start**: the app works on one phone alone ("Only
  on this phone" on the first screen). A server can be connected later in
  More, and everything recorded so far goes to it; the same baby added on
  both sides is merged in More → Children.
- **App**: time since the last feeding, sleep and diaper; which breast to
  offer next; today's records and totals, the last seven days and a chart over a period you pick (a week to the whole history), editing;
  photos of a record, marked as a problem and sent in Telegram; the
  pediatrician's contacts; share the day as text; growth with WHO
  percentiles (weight from a Xiaomi Mi Body Composition Scale 2 over
  Bluetooth), the vaccination plan by Ukraine's calendar with reminders,
  the vaccination history and a PDF report for the doctor; pumping and
  solid food; more than one child; a home screen widget, a Quick Settings
  sleep tile and a notification for each running timer;
  feeding and daily medicine reminders; light, dark and a red night
  theme; English, Ukrainian and Russian.
- **Web dashboard and wall panel**: the same "time since" cards, today's
  bar and totals, the last seven days, photos, growth with a weight line
  and the vaccination history; the records as a CSV file; a wall-panel
  mode for an always-on iPad.
- **Server**: one Go binary with SQLite and a nightly backup, run in a
  container on the NAS and reached over Tailscale; `users` and `passwd`
  commands; a login is locked for up to 15 minutes after ten wrong
  passwords.

## Layout

| Directory | What |
|---|---|
| `server/` | Go server: REST API, sync, web UI, SQLite |
| `android/` | the Android app: Kotlin, Jetpack Compose, Material 3 |
| `offline-sync/` | [the library](https://github.com/vetalguru/offline-sync) that keeps the app's records and syncs them, a git submodule |
| `api/` | `openapi.yaml`, the contract between the app and the server |
| `deploy/` | `compose.yaml` and notes for running on the NAS |
| `third_party/who-growth/` | WHO growth tables for percentiles, under the WHO's own licence |
| `plans/` | roadmap and feature plans (`pending/`, `archive/`) |
| `.github/` | CI: tests, lint, container image, APK |

## Build

**Server** (Go 1.26+):

```bash
cd server
go test ./...
go run ./cmd/babylog            # http://localhost:8080/api/version
```

Container image for the NAS and the desktop:

```bash
docker buildx build server \
  --platform linux/arm/v7,linux/amd64 \
  --build-arg VERSION=$(cat VERSION) \
  -t babylog-server:dev
```

**App** (JDK 17+, Android SDK):

```bash
cd android
./gradlew testDebugUnitTest assembleDebug
```

## Users

There is no sign-up over the network. Add users on the server; the
password is read from stdin, never from the command line:

```bash
# First parent: creates household 1 "Home"
docker exec -it babylog /babylog adduser -name "Parent 1" parent1
# Second parent joins the same household
docker exec -it babylog /babylog adduser -household-id 1 -name "Parent 2" parent2
```

On a terminal the password is asked twice without echo. Logins are
lower-cased: `a-z`, `0-9`, dot, dash, underscore. Passwords: 8 to 256
characters, stored as argon2id hashes. Each phone gets its own token; the
server keeps only its SHA-256.

```bash
# Who is there, and how many phones and browsers each has signed in
docker exec babylog /babylog users
# A new password; signed-in phones stay signed in
docker exec -it babylog /babylog passwd parent1
# A new password, and every phone and browser of parent1 must sign in again
docker exec -it babylog /babylog passwd -sign-out parent1
```

## Web dashboard

The server also serves a dashboard at its own address, for example
`http://babylog:8080/`. Sign in with the same login as on the phone. It
shows how long ago the last feeding, sleep and diaper were, running timers,
today's timeline and totals, in English, Ukrainian or Russian, with the
light, dark and red night themes. It updates itself every few seconds.

For an always-on tablet (for example an iPad on the wall), open Settings
(⚙) and choose **Wall panel**: large type, no scrolling, the screen kept on
where the browser allows it. Add it to the Home Screen to hide the browser
bar. The dashboard is plain HTML, CSS and JavaScript inside the server
binary: no build step and no third-party scripts.

## Backups

On the phone, More → Data has an automatic copy: pick a folder once (for
example make `Documents/babylog`; it stays after the app is removed), and
the app writes a copy there a minute after each change, at start and every
6 hours: `babylog-auto-<phone>-<date-time>-n<records>.json.gz`, gzip-compressed
(five years of records make about a 1 MB file; a copy over 8 MB of JSON is
written 10 minutes after the first change instead of one). Each phone keeps
its newest 10, the newest of each of the last 30 days, the newest of each
month for good, and the copy with the most records, so a sudden loss of
records on the phone can't push the last full copy out. Photo files go to
`photos/` and are never removed. Records themselves are never removed
from the phone. After a new install, "Start
without a server" asks for the folder and offers the newest copy in it.
The same screen saves a copy to a file by hand and loads one back, merging
by the same rule as sync. Without a server these copies are the only second
copy: the debug-signed APK can't be installed over the previous one, and
uninstalling clears the phone.

To keep the copies on the NAS without the babylog server, QNAP's Qfile Pro
for Android can upload that folder by itself: File Transfer → Auto upload
from selected folders → the copies folder and its `photos/` → a folder on
the NAS, with "Duplicate file name: Skip" and "Allow background file
transfers" on.

Two phones without a server can share a folder on the NAS: More → Account →
Folder on a NAS takes `//nas/share/babylog` (SMB, at home or through
Tailscale) or an https WebDAV address, and the name and password of a NAS
user, best one that can open only this folder. The first phone shows a
code; enter it on the other one. Keep the code somewhere else too: what is
in the folder is encrypted and opens only with it. The phones sync a few
seconds after a change and every 15 minutes; away from the NAS everything
waits on the phone. The server and the web page can come later: connect the
server after disconnecting the folder, and everything goes to it.

The server copies its database every night at 03:30 into
`/data/backups` and keeps the newest 14 copies. The copy is consistent
while the server keeps working (SQLite `VACUUM INTO`). Copy that folder off
the NAS too, for example with Hybrid Backup Sync, together with
`/data/photos`, where the photo files are: the database copies hold the
photo records but not the pictures.

| Variable | Default | Meaning |
|---|---|---|
| `BABYLOG_BACKUP_TIME` | `03:30` | local time of the nightly copy, or `off` |
| `BABYLOG_BACKUP_KEEP` | `14` | how many copies to keep |
| `BABYLOG_BACKUP_DIR` | `$BABYLOG_DATA/backups` | where the copies go |
| `TZ` | `UTC` | time zone for the nightly time, e.g. `Europe/Kyiv` |

A copy on demand, safe while the server runs:

```bash
docker exec babylog /babylog backup            # into BABYLOG_BACKUP_DIR
docker exec babylog /babylog backup -keep 30 /data/manual
```

To restore, stop the container, replace `/data/babylog.db` with a copy
and remove `babylog.db-wal` and `babylog.db-shm` next to it, then start
the container.

## Versions

One version for the whole repository, in [`VERSION`](VERSION)
([SemVer](https://semver.org/)). A release is the tag `vX.Y.Z`, which must
match that file. The server reports its version at `GET /api/version`; the
app shows it in Settings.

Pushing the tag makes a GitHub release (workflow `Release`) with the
release notes from CHANGELOG, the static server for `linux/arm/v7` and
`linux/amd64`, the container image for the NAS (`docker load -i`), the app
and `SHA256SUMS`. For a tag that already exists: Actions → Release → Run
workflow, with the tag.

The app is `babylog-X.Y.Z.apk`, signed with the permanent key, when the
repository has three secrets (Settings → Secrets and variables → Actions),
the same names as moneylog's with `BABYLOG_`:

| Secret | Value |
|---|---|
| `BABYLOG_KEYSTORE_BASE64` | the keystore file in base64 (`base64 -w0 babylog-release.jks`) |
| `BABYLOG_KEYSTORE_PASSWORD` | its password (the key's password is the same) |
| `BABYLOG_KEY_ALIAS` | the key's alias |

Make the key once, on your own computer, and keep the file and password
safe: an app signed with another key can't update this one.

```
keytool -genkeypair -keystore babylog-release.jks -alias babylog -keyalg RSA -keysize 4096 -validity 36500
```

Without the secrets the release has `babylog-X.Y.Z-debug.apk`, signed with
a key each build makes anew, so it can't be installed over an earlier one.

## Tests and checks

CI runs every check in its own job, on each pull request:

| Level | Server (Go) | App (Kotlin) |
|---|---|---|
| Unit | `go-test-level.sh unit`: validation, auth, config, web files | `-PtestLevel=unit`: rules, wire format, days, links |
| Integration | `go-test-level.sh integration`: SQLite, files, HTTP API | `-PtestLevel=integration`: Room, HTTP, WorkManager, Compose UI (Robolectric) |
| System | the container image on amd64, with backups and the compose file | |
| E2E | two emulators (Android 9, 12, 15) against the server container | |

Coverage: Go adds unit and integration up and fails under **81%** of
statements; Kotlin (Kover) fails under **78%** of lines
(`minLineCoverage` in `android/app/build.gradle.kts`). The reports are
artifacts of each run.

Linters: golangci-lint (`server/.golangci.yml`: vet, staticcheck, gosec,
errcheck, revive, and more) with gofmt and goimports; ktlint
(`.editorconfig`) and detekt (`android/detekt.yml`); Android lint; Redocly
for `api/openapi.yaml`; gitleaks.

Locally:

```bash
git submodule update --init      # offline-sync, for the app
cd server && ../.github/scripts/go-test-level.sh unit unit.out
golangci-lint run ./...          # v2.16.0
cd android && ./gradlew testDebugUnitTest koverLogDebug
java -jar ktlint.jar --format "**/*.kt" "**/*.kts"   # 1.8.0
```

## Contributing

One feature, one commit, written as
[Conventional Commits](https://www.conventionalcommits.org/):
`feat(android): ...`, `fix(server): ...`, `test: ...`, `ci: ...`,
`docs: ...`. No secrets and no real data in the repository.

## License

[MIT](LICENSE), except `third_party/who-growth/`: the WHO Child Growth Standards
tables there are the WHO's, under CC BY-NC-SA 3.0 IGO (see its
[LICENSE.md](third_party/who-growth/LICENSE.md)).
