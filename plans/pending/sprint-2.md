# Sprint 2: first build, in use at home

Status: **in progress**, started 2026-12-22.

Goal: the app and a web dashboard are good enough for daily use at home:
the day's timeline, editing, contacts of the pediatricians, photos, and a
server that can be backed up. Tests first: each item starts as a failing
test.

## User stories

- [x] As a parent, I back up the server's database while it runs, and keep
      the last copies.
- [x] I open the web dashboard in any browser, from a phone to a desktop,
      and sign in with my login.
- [x] On an always-on iPad, the dashboard is a wall panel: large "time
      since the last feeding, sleep, diaper", running timers, live updates,
      no scrolling, light, dark and red night mode.
- [x] I see today's timeline and summary in the app and on the web.
- [x] I edit and delete a record.
- [x] I stop a timer started on the other phone.
- [x] I keep the pediatricians' contacts and call, text or open Telegram
      with one tap; both phones see the same contacts.
- [x] I share the day's summary with the doctor.
- [x] I attach photos to a record, mark a photo as a problem and send
      problem photos to the doctor via Telegram.
- [ ] The server runs on the NAS, reachable over Tailscale, with a nightly
      backup (needs the owner's go-ahead for the install).

Added during the sprint (the night of 2026-12-22, while the owner slept):

- [x] A home screen widget (last feeding, sleep, diaper; wet diaper and
      sleep buttons).
- [x] A feeding reminder, off or 2 to 4 hours after the last feeding.
- [x] More than one child.
- [x] Growth records (weight, length, head) with a card in the app and a
      weight line on the dashboard. No WHO percentiles yet.
- [x] Vaccination records and history. No national schedule yet.
- [x] Which breast to offer next.
- [x] Photos on the dashboard.
- [x] CI: test levels as separate jobs, coverage gates (Go 80%, Kotlin
      70%), golangci-lint, ktlint, detekt; a release on a version tag.

## Design notes

- The web dashboard is plain HTML, CSS and JavaScript modules embedded in
  the server binary (`go:embed`), no build step and no third-party
  scripts. It is one more sync client: it signs in like a phone, pulls
  with `POST /api/v1/sync` and polls every few seconds for live updates.
  Strict Content-Security-Policy, no inline scripts.
- CI checks the dashboard's layout in a headless browser at 390x844,
  768x1024, 1024x768 and 1440x900: nothing overflows the window, the wall
  panel needs no scrolling.
- Backups use SQLite's `VACUUM INTO`, which makes a consistent copy while
  the server keeps writing.
- Contacts and photos are household records and sync like events.
  Photos are files on the server (`/data/photos`), compressed on the phone
  before upload; their metadata syncs, the files are fetched on demand.

## Order of work (one pull request each)

1. Release 0.1.0, archive Sprint 1, this plan.
2. Server: `babylog backup DIR` with `-keep N`.
3. Web dashboard, served by the server (sign-in, time since, running
   timers, today's timeline and summary, en/uk/ru, themes, wall panel,
   live updates), with its layout checks in CI at four window sizes. One
   pull request: the layout checks are how the page is reviewed.
4. App: today's timeline; edit and delete a record.
5. App: stop a timer started on the other phone (E2E).
6. Contract, server and app: pediatricians' contacts with call, SMS and
   Telegram.
7. App: share the day's summary.
8. Contract, server and app: photos, problem flag, send via Telegram.
9. Deploy: compose file and notes for Container Station, Tailscale and
    the nightly backup (the install itself waits for the owner).

## Waiting for the owner

- Go-ahead to install on the NAS.
- HTTPS for release builds: a Tailscale certificate, or plain HTTP inside
  the tailnet (Tailscale already encrypts the traffic).
- Where Tailscale runs for the NAS: the OpenWRT router as a subnet router,
  or a Tailscale container next to the server.
- A release signing key, kept only in GitHub secrets, before the first
  signed APK.
- Release 0.2.0 (pull request ready): merge it and push the tag.
- The vaccination schedule: which official source to build in (the
  Ministry of Health's calendar changes from 2026-01-01).
- WHO growth percentiles: the WHO tables are CC BY-NC-SA; whether that
  fits this MIT repository.
- The smart scale's exact model, before reading it over Bluetooth.
