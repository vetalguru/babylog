# Sprint 0: skeleton

Status: **done** 2026-12-22.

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
- [x] NAS check over SSH (2026-12-22): page size 4 KB (from
      `/proc/self/smaps`; busybox has no `getconf`), kernel 4.2.8 armv7l,
      QTS 5.2.11, ~580 MB free incl. cache, Docker 26.1.4-qnap2 with
      compose v2.27.1, cgroup v1. Docker over SSH is not in PATH:
      `/share/CACHEDEV1_DATA/.qpkg/container-station/bin/docker`
- [ ] First run of the image in Container Station on the TS-431P (moved to Sprint 2, with Tailscale and backups)

## Notes

- The TS-431P is 32-bit ARM (Annapurna Labs AL-212) with 1 GB RAM. Related
  32-bit ARM QNAP models use a 32 KB memory page, on which newer Alpine,
  Debian bookworm and Ubuntu 24.04 images crash; a static Go binary in a
  `FROM scratch` image avoids their userland. Check the page size first.
- Tailscale's QNAP package is published for x86-64 and arm64. For this NAS:
  Tailscale on the OpenWRT router as a subnet router, or the static
  Tailscale binary in a container. To try in Sprint 2.
