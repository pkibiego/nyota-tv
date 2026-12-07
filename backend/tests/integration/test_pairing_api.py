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
