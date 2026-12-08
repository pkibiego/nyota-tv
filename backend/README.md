# Nyota Control

FastAPI management service for Nyota TV.

## Local development

```bash
cd backend
uv sync
cp .env.example .env
uv run alembic upgrade head
uv run python -m nyota_control.cli create-admin --username owner
uv run python -m nyota_control.cli seed-policies
uv run uvicorn nyota_control.main:app --reload --host 127.0.0.1 --port 8000
```

OpenAPI: <http://127.0.0.1:8000/docs>

## Tests

```bash
uv run pytest
```

No real WireGuard or AdGuard instance is required; tests use fakes.

## Admin UI

The private admin UI is served at `/admin` and reuses the API session/CSRF
model. It includes TOTP MFA, owner/admin user management, allowlists, system
health and an owner-only opt-in 24-hour query view.

Set a Fernet key for MFA secrets in `.env`:

```bash
python - <<'PY'
from cryptography.fernet import Fernet
print(Fernet.generate_key().decode())
PY
```

Add it as `NYOTA_MFA_ENCRYPTION_KEY=...`. Back it up with the database; losing
it invalidates enrolled TOTP secrets.

The admin UI is enabled on the same app; open <http://127.0.0.1:8000/admin>
after creating the owner account.

The production deployment on `production server` is documented in
[`deploy/production-runbook.md`](deploy/production-runbook.md): public API at
`https://nyota.tands.co.ke`, Tailscale-only admin at
`https://admin.nyota.tands.co.ke/admin`, dedicated `wg-nyota`, and an isolated
AdGuard instance. Existing `wg0`, AdGuard and nginx sites are untouched.

## Pairing a TV

Open **Devices** in the admin UI after the TV requests pairing. Compare the code
shown on the TV with the pending row, then choose **Authorize**. The TV receives
a one-time enrolment token and completes enrolment automatically. Pairing codes
expire after 10 minutes.

## Production

Deployment is intentionally not performed by this sub-project. Read
`deploy/README.md` first. The existing `production server` services must not be
changed or stopped.
