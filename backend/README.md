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

## Production

Deployment is intentionally not performed by this sub-project. Read
`deploy/README.md` first. The existing `production server` services must not be
changed or stopped.
