# Sprint 0: skeleton

Status: **in progress**, started 2026-12-22.

Goal: a repository where every part builds and is tested by CI, before any
feature is written.

- [x] Repository basics: MIT license, README, VERSION, CHANGELOG, .gitignore
- [x] Server: Go module, `GET /healthz`, `GET /api/version`, tests
- [x] Container image: `linux/arm/v7` and `linux/amd64`, `FROM scratch`
- [x] API contract: `api/openapi.yaml`
- [x] Android app skeleton: Kotlin, Compose, Material 3, version on screen
- [x] CI: Go tests and lint, image build, Android lint, tests and debug APK,
      secrets scan, VERSION check
- [x] CI E2E job: two emulators per Android version + the server container
- [x] Languages: English, Ukrainian, Russian
- [ ] NAS check over SSH (by hand): `getconf PAGESIZE`, `free -m`,
      Container Station version, `docker info`
- [ ] First run of the image in Container Station on the TS-431P

## Notes

- The TS-431P is 32-bit ARM (Annapurna Labs AL-212) with 1 GB RAM. Related
  32-bit ARM QNAP models use a 32 KB memory page, on which newer Alpine,
  Debian bookworm and Ubuntu 24.04 images crash; a static Go binary in a
  `FROM scratch` image avoids their userland. Check the page size first.
- Tailscale's QNAP package is published for x86-64 and arm64. For this NAS:
  Tailscale on the OpenWRT router as a subnet router, or the static
  Tailscale binary in a container. To try in Sprint 2.
