KEY = "MDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDA="


def test_pairing_request_and_poll(client):
    created = client.post(
        "/api/v1/enrolment/pairings",
        json={"display_name": "Living Room", "device_public_key": KEY},
    )
    assert created.status_code == 201
    body = created.json()
    assert body["code"][4] == "-"
    assert len(body["poll_token"]) >= 40

    pending = client.get(
        f"/api/v1/enrolment/pairings/{body['code']}",
        headers={"Authorization": f"Bearer {body['poll_token']}"},
    )
    assert pending.status_code == 200
    assert pending.json()["status"] == "pending"


def test_pairing_poll_rejects_wrong_token(client):
    created = client.post(
        "/api/v1/enrolment/pairings",
        json={"display_name": "Living Room", "device_public_key": KEY},
    ).json()
    response = client.get(
        f"/api/v1/enrolment/pairings/{created['code']}",
        headers={"Authorization": "Bearer wrong"},
    )
    assert response.status_code == 404


from nyota_control.db.models import AdminUser
from nyota_control.security import hash_password


def _login(client, db_session):
    db_session.add(
        AdminUser(
            username="owner",
            password_hash=hash_password("correct horse"),
            role="owner",
        )
    )
    db_session.commit()
    response = client.post(
        "/api/v1/admin/auth/login",
        json={"username": "owner", "password": "correct horse"},
    )
    assert response.status_code == 200
    return response.json()["csrf_token"]


def test_admin_lists_and_approves_pairing(client, db_session):
    csrf = _login(client, db_session)
    created = client.post(
        "/api/v1/enrolment/pairings",
        json={"display_name": "Living Room", "device_public_key": KEY},
    ).json()
    pending = client.get("/api/v1/admin/pairings?status=pending").json()
    assert len(pending) == 1
    assert pending[0]["code"] == created["code"]

    approved = client.post(
        f"/api/v1/admin/pairings/{pending[0]['id']}/approve",
        json={"display_name": "Lounge TV"},
        headers={"X-CSRF-Token": csrf},
    )
    assert approved.status_code == 200
    assert approved.json()["status"] == "approved"

    polled = client.get(
        f"/api/v1/enrolment/pairings/{created['code']}",
        headers={"Authorization": f"Bearer {created['poll_token']}"},
    )
    assert polled.status_code == 200
    assert polled.json()["status"] == "approved"
    assert polled.json()["enrolment_token"]


def test_admin_denies_pairing_and_requires_csrf(client, db_session):
    csrf = _login(client, db_session)
    client.post(
        "/api/v1/enrolment/pairings",
        json={"display_name": "Bedroom", "device_public_key": KEY},
    )
    pairing_id = client.get("/api/v1/admin/pairings").json()[0]["id"]
    assert client.post(f"/api/v1/admin/pairings/{pairing_id}/deny").status_code == 403
    denied = client.post(
        f"/api/v1/admin/pairings/{pairing_id}/deny",
        headers={"X-CSRF-Token": csrf},
    )
    assert denied.status_code == 200
    assert denied.json()["status"] == "denied"

OTHER_KEY = "MTExMTExMTExMTExMTExMTExMTExMTExMTExMTExMTE="


def test_pairing_token_is_bound_to_the_pairing_device_key(client, db_session):
    csrf = _login(client, db_session)
    created = client.post(
        "/api/v1/enrolment/pairings",
        json={"display_name": "Living Room", "device_public_key": KEY},
    ).json()
    pending = client.get("/api/v1/admin/pairings?status=pending").json()
    approved = client.post(
        f"/api/v1/admin/pairings/{pending[0]['id']}/approve",
        json={},
        headers={"X-CSRF-Token": csrf},
    )
    assert approved.status_code == 200

    polled = client.get(
        f"/api/v1/enrolment/pairings/{created['code']}",
        headers={"Authorization": f"Bearer {created['poll_token']}"},
    )
    assert polled.status_code == 200
    assert polled.json()["status"] == "approved"
    token = polled.json()["enrolment_token"]
    assert token

    def redeem(key):
        return client.post(
            "/api/v1/enrolment/redeem",
            json={
                "token": token,
                "display_name": "Living Room",
                "device_public_key": key,
                "app_version": "0.3.3",
                "android_version": "12",
            },
        )

    # A pairing-issued token belongs to exactly one device key.
    assert redeem(OTHER_KEY).status_code == 400
    # The rejected attempt must not burn the token for the right key.
    assert redeem(KEY).status_code == 201
