# Changelog

All notable changes are listed here. The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/), versions follow
[Semantic Versioning](https://semver.org/). Entries come from the
Conventional Commits messages of each release.

## [Unreleased]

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
