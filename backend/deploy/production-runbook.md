# Nyota TV — production deployment runbook

Deployed alongside existing services without modifying them. The existing
WireGuard interface, AdGuard Home instance, reverse-proxy sites, Docker
containers and databases were not modified.

## Endpoints

| Purpose | Endpoint |
|---|---|
| Public API | `https://nyota.tands.co.ke/api/v1` |
| Health | `https://nyota.tands.co.ke/health/live` / `ready` |
| Admin UI | `https://admin.nyota.tands.co.ke/admin` (Tailscale only) |
| WireGuard | `nyota.tands.co.ke:51821/udp` |
| Private DNS | `10.67.0.1:53` (DNAT to `10.67.0.1:15353`) |

`admin.nyota.tands.co.ke` resolves to the production host's tailnet address;
the public A record only works from the tailnet.

## Network

- `wg-nyota` subnet `10.67.0.0/24`, server `10.67.0.1/24`, UDP 51821.
- Existing `wg0` on UDP 443 and `10.0.0.0/24` was untouched.
- Public DNS 53 stays closed; UFW allows 53 only from `10.0.0.0/24` and
  `10.67.0.0/24`.
- UFW adds: `51821/udp`, and `53`/`15353` from `10.67.0.0/24`.
- DNAT on `wg-nyota`: UDP/TCP 53 → `10.67.0.1:15353`.
- Existing AdGuard Home was not changed.

## Services

- `wg-quick@wg-nyota.service`
- `nyota-adguard.service` — isolated AdGuard Home v0.107.77; DNS
  `10.67.0.1:15353`, admin `127.0.0.1:6061`; 24-hour in-memory query log
  (no file persistence).
- `nyota-control.service` — Uvicorn on `127.0.0.1:8001`, dedicated service
  user, environment in `<config-dir>/nyota.env`, SQLite in `<data-dir>/nyota.db`.
- `nyota-backup.timer` — daily encrypted backup at 03:15.

## Owner access

The initial owner account is provisioned on the server with a temporary
password stored root-only. Open the admin UI over Tailscale; the first login
forces a password change. Then enable TOTP under **Security**.

## Backups

Encrypted backups are kept root-only on the server with 14-day retention. The
encryption passphrase is stored root-only separately; back it up separately
from the repository. Restore by decrypting with the passphrase, restoring the
database, AdGuard configuration and WireGuard configuration to their configured
locations, then restarting `nyota-adguard` and `nyota-control`.

## Certificate and DNS

- DNS records are DNS-only: the public API name points to the production host's
  public address, and the admin name points to its tailnet address.
- The Let's Encrypt certificate for both names uses DNS-01 via provider
  credentials stored on the server.
- The nginx site is added additively; existing sites were not replaced.

## Verification performed

- `wg-nyota` handshake with a temporary test peer.
- DNS over UDP and TCP through the tunnel.
- Blocked-domain test returned `0.0.0.0`.
- Public DNS 53 unreachable; private AdGuard admin port unreachable publicly.
- Public API health 200; `/admin` and `/api/v1/admin` 404 on the public host.
- Tailscale admin page 200; admin over the public IP 403.
- Owner login/password change; overview/system/allowlist/query-log APIs.
- Live allowlist apply against AdGuard; filter list refresh.
- Encrypted backup created by the timer service.

## Updating an existing deployment

`<install-dir>` is a copy of `backend/`, not a git clone, and its `.venv` holds an
editable install that points back at that directory. So an update is: copy the tree,
migrate, restart — in that order, never `git pull` on the box.

```bash
# from the workstation, in backend/
rsync -az --exclude .venv --exclude __pycache__ --exclude .pytest_cache \
  src alembic pyproject.toml <production-host>:/tmp/nyota-stage/

ssh <production-host> 'set -e
  sudo cp -a <install-dir> <install-dir>.bak-$(date +%Y%m%d-%H%M)
  sudo -u nyota-control sqlite3 <data-dir>/nyota.db \
    ".backup <data-dir>/nyota-pre-$(date +%Y%m%d-%H%M).db"
  sudo rsync -a --delete /tmp/nyota-stage/src/ <install-dir>/src/
  sudo rsync -a --delete /tmp/nyota-stage/alembic/ <install-dir>/alembic/
  sudo cp /tmp/nyota-stage/pyproject.toml <install-dir>/pyproject.toml
  sudo chown -R nyota-control:nyota-control <install-dir>/src \
    <install-dir>/alembic <install-dir>/pyproject.toml
  sudo uv pip install --no-deps -e <install-dir> \
    --python <install-dir>/.venv/bin/python
  sudo -u nyota-control bash -c "set -a; . <config-dir>/nyota.env; set +a; \
    cd <install-dir> && .venv/bin/alembic upgrade head"
  sudo systemctl restart nyota-control'
```

Then prove it on the live host, not in the repo:

```bash
curl -s -o /dev/null -w '%{http_code} ' https://nyota.tands.co.ke/health/live   # 200
curl -s -o /dev/null -w '%{http_code} ' https://nyota.tands.co.ke/openapi.json # 404
curl -s -o /dev/null -w '%{http_code} ' https://nyota.tands.co.ke/docs         # 404
curl -s -o /dev/null -w '%{http_code} ' https://nyota.tands.co.ke/api/v1/device/config  # 401
sudo -u nyota-control sqlite3 <data-dir>/nyota.db \
  "select substr(device_id,1,8), app_version, datetime(observed_at) \
   from device_heartbeats order by observed_at desc limit 3;"                  # fresh beats
```

`uv pip install -e` matters even when no dependency changed: without it a newly added
`[project.scripts]` entry point does not exist in the venv, and a timer that calls
`nyota-control …` fails with status 127.

## Retention

`nyota-purge.timer` runs daily after the backup and executes
`nyota-control purge-heartbeats --days 90` then `nyota-control purge-rate-limits --hours 24`.
Both tables otherwise grow forever.

## Rollback

Remove only Nyota resources; never remove existing services/sites:

```bash
sudo systemctl disable --now nyota-backup.timer nyota-control.service nyota-adguard.service wg-quick@wg-nyota.service
sudo rm -f <nginx-site-file>
sudo nginx -t && sudo systemctl reload nginx
sudo ufw delete allow 51821/udp
sudo ufw delete allow from 10.67.0.0/24 to any port 53 proto udp
sudo ufw delete allow from 10.67.0.0/24 to any port 53 proto tcp
sudo ufw delete allow from 10.67.0.0/24 to any port 15353 proto udp
sudo ufw delete allow from 10.67.0.0/24 to any port 15353 proto tcp
```

Then remove `<wireguard-config>`, the AdGuard and Control install/config/data
directories, the two new units and the DNS records.
