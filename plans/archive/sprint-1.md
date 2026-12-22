# Sprint 1: MVP core, recording and sync

Status: **done** 2026-12-22, released as 0.1.0.

Goal: both phones record feedings, sleep, diapers, walks and health notes,
offline too, and see each other's records through the server. Tests first:
each item below starts as a failing test.

## User stories

- [x] As a parent, I sign in on my phone with my login and password, and
      the app keeps me signed in on that phone.
- [x] I start and stop breastfeeding with one tap and pick the side.
- [x] I record a bottle of breast milk or formula in ml.
- [x] I start and stop sleep; I record a diaper (wet, dirty, both).
- [x] I start and stop a walk.
- [x] I keep a health note: what (rash, fever, ...), when, a note and an
      optional temperature.
- [x] I see how long ago the last feeding, sleep and diaper were.
- [x] I record without a network; the record is sent when the network is back.
- [x] I see the records made on the other phone.
- [x] I switch the dark theme on and off, and inside it the red night mode.

## Server design

Data model (SQLite, numbered migrations, `schema_version` table):

| Table | Columns |
|---|---|
| `households` | id, name, created_at |
| `users` | id, household_id, login (unique), display_name, password_hash (argon2id), created_at |
| `tokens` | id, user_id, token_hash (SHA-256), device_name, created_at, last_used_at |
| `children` | id (UUID from the client), household_id, name, birth_date, sex, updated_at, deleted, server_seq |
| `events` | id (UUID from the client), household_id, child_id, type, started_at, ended_at, payload (JSON), author_user_id, device_id, updated_at, deleted, server_seq |

- Every query filters by the caller's `household_id`: a household never sees
  another household's data, and a test checks that for every endpoint.
- Users are created on the server with `babylog adduser` (the password from
  stdin, never on the command line). No sign-up over the network.
- Sign-in returns a random token; the server stores only its SHA-256.

Sync: one call, `POST /api/v1/sync`, pushes the phone's changes and pulls
everything newer than the phone's cursor.

- Records are never edited in place by the client's word alone: the server
  keeps the version with the later `updated_at`; on a tie, the larger
  `device_id` wins. Deleting is a flag (`deleted: true`), so a delete syncs
  like any change.
- The server gives every accepted change the next `server_seq`; the
  response carries the new cursor, the largest `server_seq` returned.
- Sending the same change twice is harmless (same id, same `updated_at`).

Event types and their payloads (validated on the server and in the app):

| Type | Times | Payload |
|---|---|---|
| `feeding` | start, end (empty while running) | `kind`: `breast`, `bottle_breastmilk`, `formula`, `solid`; for `breast`: `side` (`left`, `right`, `both`); for bottles: `amount_ml` 1 to 500 |
| `sleep` | start, end | none |
| `diaper` | a moment (start = end) | `wet`, `dirty` (at least one true), optional `color` |
| `walk` | start, end | none |
| `health` | a moment | `kind`: `rash`, `fever`, `vomiting`, `cough`, `other`; optional `temperature_c` 34.0 to 43.0; optional `note` up to 2000 characters |

An event with an end before its start, a time more than 24 hours in the
future, an unknown type or an invalid payload is rejected with 422 and the
field that is wrong.

## Order of work (one pull request each)

1. Contract: `api/openapi.yaml` gets sign-in, children, events and sync.
2. Server: storage and migrations.
3. Server: users, sign-in and tokens, `babylog adduser`.
4. Server: event validation.
5. Server: sync with conflict rules and household isolation.
6. App: Room database, models and validation (same rules as the server).
7. App: sign-in and server address in Settings.
8. App: the "now" screen and recording buttons, offline first.
9. App: background sync with WorkManager.
10. App: theme settings (dark, red night mode).
11. E2E: two phones record offline, sync, and each sees the other's records.

## Result

All eleven pull requests are merged (#11, #12, #14, #15, #16, #17, #19 to
#25, with the E2E fix #13). The E2E job runs both phones against the server
container on Android 9, 12 and 15: phone A records offline and syncs, phone
B sees A's records and adds its own, phone A sees B's.

Moved to Sprint 2:

- First run on the NAS (with Tailscale and backups): needs the owner's
  go-ahead.
- How release builds reach the NAS: release builds accept HTTPS only, so
  the server needs a certificate (for example `tailscale cert` on a
  `*.ts.net` name), or the app allows plain HTTP inside the tailnet.
