# Option A: Tailscale in a container on the NAS, with HTTPS

The phones and the iPad reach babylog at
`https://babylog.<tailnet>.ts.net`, with a real certificate. The app's
release build accepts only HTTPS, so it works as it is. Nothing changes on
the router, and nothing is reachable from the internet.

| | |
|---|---|
| Runs on | the NAS, as a second container next to `babylog` |
| Address for the app | `https://babylog.<tailnet>.ts.net` |
| Certificate | Let's Encrypt, got and renewed by Tailscale |
| RAM | about 30 to 50 MB (limit 128 MB) |
| Router | unchanged |

Trade-off: the name `babylog.<tailnet>.ts.net` appears in the public
Certificate Transparency logs, as for any Let's Encrypt certificate. The
name tells nothing else; the server answers only inside the tailnet.

## Once, in the Tailscale admin console

1. **DNS**: turn on MagicDNS and **HTTPS Certificates**
   (admin console → DNS).
2. **Keys**: generate an auth key (admin console → Settings → Keys):
   one-off, not ephemeral, not pre-approved unless you use device approval.
3. After the first start: on the `babylog` machine, **Disable key
   expiry**, so it does not drop out of the tailnet after 180 days.

## On the NAS

```bash
cd /share/Container/babylog-deploy           # the deploy/ folder of the repo
mkdir -p /share/Container/babylog-tailscale  # the node's state
cp tailscale/tailscale.env.example tailscale/tailscale.env
vi tailscale/tailscale.env                   # TS_AUTHKEY=tskey-auth-...
chmod 600 tailscale/tailscale.env

docker compose -f compose.yaml -f tailscale/compose.tailscale.yaml up -d
docker logs babylog-tailscale | tail -20     # "Startup complete"
```

Over SSH on QTS, Docker is
`/share/CACHEDEV1_DATA/.qpkg/container-station/bin/docker`.

## Check

From a phone or computer in the tailnet:

```bash
curl https://babylog.<tailnet>.ts.net/healthz      # ok
curl https://babylog.<tailnet>.ts.net/api/version
```

The first HTTPS request can take a few seconds while the certificate is
issued. In the app: Settings → server → `babylog.<tailnet>.ts.net`
(the app adds `https://`).

## Undo

```bash
docker compose -f compose.yaml -f tailscale/compose.tailscale.yaml rm -sf tailscale
```

Then remove the `babylog` machine in the admin console. The database is
not touched.
