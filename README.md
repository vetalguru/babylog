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
