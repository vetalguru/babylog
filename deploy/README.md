# Running babylog on the NAS

Written for the QNAP TS-431P (32-bit ARM, 1 GB RAM, QTS 5.2, Container
Station with Docker 26 and compose v2), but any Docker host works.

## 1. Get the image onto the NAS

The image is built from `server/Dockerfile` for `linux/arm/v7`. Until CI
publishes it, build it on a computer with Docker and copy it over SSH:

```bash
cd server
docker buildx build --platform linux/arm/v7 --load -t babylog-server:0.1.0 \
  --build-arg VERSION="$(cat ../VERSION)" --build-arg COMMIT="$(git rev-parse --short HEAD)" .
docker save babylog-server:0.1.0 | gzip | ssh -p 2222 admin@nas \
  'gunzip | /share/CACHEDEV1_DATA/.qpkg/container-station/bin/docker load'
```

Over SSH, Docker is not in `PATH` on QTS; the full path is above.

## 2. Start it

```bash
# On the NAS, once: a folder for the database and backups, owned by the
# container's user (65532).
mkdir -p /share/Container/babylog && chown -R 65532:65532 /share/Container/babylog

# Copy deploy/compose.yaml to the NAS, then:
docker compose -f compose.yaml up -d
docker compose -f compose.yaml exec babylog /babylog adduser -name "Parent 1" parent1
docker compose -f compose.yaml exec babylog /babylog adduser -household-id 1 -name "Parent 2" parent2
```

In Container Station the same file can be used as an Application (Create
Application, paste the YAML). The container runs read-only, without
capabilities, as uid 65532, limited to 256 MB of RAM.

Check: `http://<nas-ip>:8080/healthz` answers `ok`, and
`http://<nas-ip>:8080/` shows the web dashboard's sign-in.

## 3. Backups

The server copies the database every night at 03:30 Kyiv time into
`/share/Container/babylog/backups` and keeps 14 copies (see the main
README). Add that folder to a Hybrid Backup Sync job so a copy also leaves
the NAS. To restore: stop the container, put a copy in place of
`babylog.db`, delete `babylog.db-wal` and `babylog.db-shm`, start it.

## 4. Reaching it from the phones (Tailscale)

The NAS has no public address; the phones reach it over Tailscale. Two
ways, both without opening ports on the router:

- **Subnet router on the OpenWRT router**: steps in
  [openwrt/README.md](openwrt/README.md). Tailscale on the router
  announces only the NAS; the phones use `http://<nas-ip>:8080`. Plain
  HTTP inside the tailnet (WireGuard encrypts the traffic), so the app's
  release build needs to allow HTTP for that address first.
- **Tailscale next to babylog on the NAS** (a second container,
  `tailscale serve`): steps in [tailscale/README.md](tailscale/README.md),
  compose file `tailscale/compose.tailscale.yaml`. The phones use
  `https://babylog.<tailnet>.ts.net` with a real certificate, so the
  app's release build works as it is (HTTPS only).

| | Option A: container on the NAS | Option B: OpenWrt router |
|---|---|---|
| Address in the app | `https://babylog.<tailnet>.ts.net` | `http://<nas-ip>:8080` |
| Certificate | yes (Let's Encrypt) | none, plain HTTP inside the tailnet |
| App change | none | allow HTTP in release builds |
| Runs on | NAS, +30 to 50 MB RAM | router, about 30 MB flash |
| Also reaches | babylog only | the NAS's address (all its ports, unless filtered) |

Which one to use is the owner's decision; nothing is installed on the NAS
or the router without it.
