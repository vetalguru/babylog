# babylog

[![CI](https://github.com/vetalguru/babylog/actions/workflows/ci.yml/badge.svg?branch=master)](https://github.com/vetalguru/babylog/actions/workflows/ci.yml)

Baby tracker for two parents: feeding, sleep, diapers and walks, recorded on
two Android phones and kept in sync through a small self-hosted server that
also serves a web page with statistics.

- **Server**: Go, SQLite, one static binary with the web UI built in; a
  container image for `linux/arm/v7` (QNAP TS-431P) and `linux/amd64`.
- **App**: Kotlin, Jetpack Compose, Material 3; offline first, syncs later.
- **Access from outside home**: through a VPN (Tailscale), no open ports.

Status: Sprint 0, the skeleton. Plan and backlog: [`plans/`](plans/).

## Layout

| Directory | What |
|---|---|
| `server/` | Go server: REST API, sync, web UI, SQLite |
| `android/` | the Android app: Kotlin, Jetpack Compose, Material 3 |
| `api/` | `openapi.yaml`, the contract between the app and the server |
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

## Versions

One version for the whole repository, in [`VERSION`](VERSION)
([SemVer](https://semver.org/)). A release is the tag `vX.Y.Z`, which must
match that file. The server reports its version at `GET /api/version`; the
app shows it in Settings.

## Contributing

One feature, one commit, written as
[Conventional Commits](https://www.conventionalcommits.org/):
`feat(android): ...`, `fix(server): ...`, `test: ...`, `ci: ...`,
`docs: ...`. No secrets and no real data in the repository.

## License

[MIT](LICENSE)
