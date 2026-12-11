# Deployment notes

The live `production server` deployment is documented in
[`production-runbook.md`](production-runbook.md). Read it first.

This directory is an additive reference. Do not deploy it over an existing
service without inspecting the server first.

1. Read-only inspect existing services, ports, reverse-proxy configuration,
   WireGuard interfaces and firewall rules.
2. Choose an unused WireGuard interface (default `wg-nyota`) and UDP port
   (default 51821). Never touch `wg0` or another existing interface.
3. Create dedicated service users and directories for Nyota Control and Nyota
   AdGuard.
4. Install the API under `<install-dir>`, run Alembic, seed policies and
   create the owner account.
5. Add the nginx site additively; do not replace existing sites. The Caddy
   example is an alternative for a server that uses Caddy.
6. Keep AdGuard Home's admin UI private. The live deployment uses an isolated
   AdGuard instance, not the existing public DNS instance.
7. Back up the SQLite database, AdGuard configuration and WireGuard server
   configuration with encryption, and document the rollback path.
8. Prune the tables that only grow: `nyota-control purge-heartbeats --days 90` and
   `nyota-control purge-rate-limits --hours 24` (rate-limit rows are dead once their
   window has passed). Run both from the same timer that creates the backup, after it.

The API binds to `127.0.0.1:8001`; nginx terminates TLS for
`nyota.tands.co.ke` and `admin.nyota.tands.co.ke`.
