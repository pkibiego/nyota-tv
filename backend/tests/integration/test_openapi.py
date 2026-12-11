def test_openapi_and_docs_are_closed_by_default(client):
    """Production keeps the schema private; the test app uses env=test, so it is closed."""
    assert client.get("/openapi.json").status_code == 404
    assert client.get("/docs").status_code == 404
    assert client.get("/redoc").status_code == 404


def test_openapi_contains_the_public_contract(settings):
    """The contract still exists; it is simply not served unless expose_docs is set."""
    from nyota_control.main import create_app

    app = create_app(settings.model_copy(update={"expose_docs": True}))
    paths = app.openapi()["paths"]
    expected = {
        "/api/v1/enrolment/redeem",
        "/api/v1/device/config",
        "/api/v1/device/heartbeat",
        "/api/v1/device/status",
        "/api/v1/admin/auth/login",
        "/api/v1/admin/auth/logout",
        "/api/v1/admin/me",
        "/api/v1/admin/devices",
        "/api/v1/admin/enrolment-tokens",
        "/api/v1/admin/policies",
        "/api/v1/admin/overview",
        "/api/v1/admin/audit",
        "/api/v1/admin/reconcile",
        "/health/live",
        "/health/ready",
    }
    assert expected.issubset(set(paths))
