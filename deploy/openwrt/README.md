# Option B: Tailscale on the OpenWrt router (subnet router)

Tailscale runs on the router and lets the tailnet reach the NAS on the
home network. Nothing new runs on the NAS. The phones use the NAS's LAN
address, `http://<nas-ip>:8080`.

| | |
|---|---|
| Runs on | the OpenWrt router |
| Address for the app | `http://<nas-ip>:8080` (plain HTTP inside the tailnet) |
| Encryption | WireGuard between the phone and the router; plain HTTP on the LAN |
| Router needs | OpenWrt 23.05 or newer, about 30 MB free flash, 256 MB RAM or more |
| App | **needs a change first**: release builds accept HTTPS only (below) |

## Before choosing this option

The app's release build refuses plain HTTP (`allowHttp` is on only in
debug builds, and Android blocks cleartext traffic unless the app's
network security config allows it). Option B needs an app change that
allows `http://` for the NAS's address. That is a decision about the
app's security, so it is not made here. Option A (Tailscale container
with HTTPS, `deploy/tailscale`) needs no app change.

## On the router

Check the space first:

```sh
df -h /overlay    # about 30 MB free
free -m           # 256 MB of RAM or more
```

Install (OpenWrt 23.05 and 24.10 use opkg, 25.x uses apk):

```sh
opkg update && opkg install tailscale        # or: apk update && apk add tailscale
/etc/init.d/tailscale enable
/etc/init.d/tailscale start
```

An interface and a firewall zone for the tailnet, forwarding to the LAN
only:

```sh
uci set network.tailscale=interface
uci set network.tailscale.proto='unmanaged'
uci set network.tailscale.device='tailscale0'
uci commit network

uci add firewall zone
uci set firewall.@zone[-1].name='tailscale'
uci set firewall.@zone[-1].network='tailscale'
uci set firewall.@zone[-1].input='ACCEPT'
uci set firewall.@zone[-1].output='ACCEPT'
uci set firewall.@zone[-1].forward='REJECT'
uci set firewall.@zone[-1].masq='1'
uci set firewall.@zone[-1].mtu_fix='1'
uci add firewall forwarding
uci set firewall.@forwarding[-1].src='tailscale'
uci set firewall.@forwarding[-1].dest='lan'
uci commit firewall
/etc/init.d/network reload
/etc/init.d/firewall reload
```

Join the tailnet and announce **only the NAS**, not the whole LAN:

```sh
tailscale up --advertise-routes=<nas-ip>/32 --accept-dns=false
# open the login URL it prints, sign in
```

## In the Tailscale admin console

1. Machines → the router → Edit route settings: **approve** the
   `<nas-ip>/32` route.
2. Machines → the router: **Disable key expiry**.
3. On each phone: in the Tailscale app, subnet routes are used by default
   on Android; check that the NAS answers.

## Check

From a phone in the tailnet, away from home Wi-Fi (mobile data):

```
http://<nas-ip>:8080/healthz     -> ok
```

## Undo

```sh
tailscale down
/etc/init.d/tailscale disable && /etc/init.d/tailscale stop
opkg remove tailscale        # or: apk del tailscale
```

Then delete the `tailscale` interface, zone and forwarding in LuCI
(Network → Interfaces, Network → Firewall) and remove the router in the
admin console.
