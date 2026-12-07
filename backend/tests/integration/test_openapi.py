def test_openapi_contains_the_public_contract(client):
    schema = client.get("/openapi.json").json()
    paths = schema["paths"]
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
