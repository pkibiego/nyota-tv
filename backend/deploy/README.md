# Deployment notes

This is an additive deployment example. Do not deploy it over an existing
service without inspecting `production server` first.

1. Read-only inspect existing services, ports, reverse-proxy configuration,
   WireGuard interfaces and firewall rules.
2. Choose an unused WireGuard interface (default `wg-nyota`) and UDP port
   (default 51821). Never touch `wg0` or another existing interface.
3. Create a dedicated `nyota-control` service user and `<data-dir>`.
4. Install the API under `<install-dir>`, run Alembic, seed policies and
   create the owner account via the CLI.
5. Add the Caddy site block additively; do not replace the existing Caddyfile.
6. Keep AdGuard Home's admin UI private.
7. Back up the SQLite database and WireGuard server configuration, and document
   a rollback path.

The API binds to `127.0.0.1:8000`; Caddy terminates TLS for
`nyota.tands.co.ke`.
