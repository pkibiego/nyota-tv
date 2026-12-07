from nyota_control.db.models import AdminUser, Policy
from nyota_control.security import hash_password

KEY = "MDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDA="


def _seed_admin_and_policy(db_session):
    admin = AdminUser(
        username="owner",
        password_hash=hash_password("correct horse"),
        role="owner",
    )
    policy = Policy(
        name="aggressive",
        filtering_profile="aggressive",
        enabled_categories=["advertising", "tracking"],
        is_default=True,
    )
    db_session.add_all([admin, policy])
    db_session.commit()
    return admin


def _login(client):
    response = client.post(
        "/api/v1/admin/auth/login",
        json={"username": "owner", "password": "correct horse"},
    )
    assert response.status_code == 200
    return response.json()["csrf_token"]


def test_redeem_creates_device_credential_and_peer(client, db_session):
    _seed_admin_and_policy(db_session)
    csrf = _login(client)

    created = client.post(
        "/api/v1/admin/enrolment-tokens",
        json={"display_name": "Living Room"},
        headers={"X-CSRF-Token": csrf},
    )
    assert created.status_code == 201
    token = created.json()["token"]

    redeemed = client.post(
        "/api/v1/enrolment/redeem",
        json={
            "token": token,
            "display_name": "Living Room",
            "device_public_key": KEY,
            "app_version": "0.1.0",
            "android_version": "9",
        },
    )
    assert redeemed.status_code == 201
    body = redeemed.json()
    assert body["api_token"]
    assert body["config"]["address"] == "10.66.0.2/32"
    assert body["config"]["dns"] == "10.66.0.1"
    assert body["config"]["allowed_ips"] == "10.66.0.1/32"
    assert body["config"]["endpoint"] == "nyota.tands.co.ke:51821"

    refreshed = client.get("/api/v1/admin/enrolment-tokens")
    assert refreshed.status_code == 200
    assert refreshed.json()["items"][0]["redeemed_at"] is not None


def test_replay_and_duplicate_key_are_rejected(client, db_session):
    _seed_admin_and_policy(db_session)
    csrf = _login(client)
    token = client.post(
        "/api/v1/admin/enrolment-tokens",
        json={"display_name": "Bedroom"},
        headers={"X-CSRF-Token": csrf},
    ).json()["token"]

    payload = {
        "token": token,
        "display_name": "Bedroom",
        "device_public_key": KEY,
        "app_version": "0.1.0",
        "android_version": "9",
    }
    assert client.post("/api/v1/enrolment/redeem", json=payload).status_code == 201
    assert client.post("/api/v1/enrolment/redeem", json=payload).status_code == 400

    new_token = client.post(
        "/api/v1/admin/enrolment-tokens",
        json={"display_name": "Bedroom 2"},
        headers={"X-CSRF-Token": csrf},
    ).json()["token"]
    duplicate = {**payload, "token": new_token}
    assert client.post("/api/v1/enrolment/redeem", json=duplicate).status_code == 409
