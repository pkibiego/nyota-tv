from nyota_control.db.models import Device
from nyota_control.peers.fake import FakePeerManager
from nyota_control.services.reconcile import reconcile_peers

KEY = "MDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDA="


def test_reconcile_adds_desired_and_removes_unknown(db_session):
    db_session.add(
        Device(
            id="device-1",
            display_name="Living Room",
            device_public_key=KEY,
            tunnel_address="10.66.0.2",
            status="active",
        )
    )
    db_session.commit()

    peers = FakePeerManager()
    peers.add_peer("unknown-key", "10.66.0.99/32")
    result = reconcile_peers(db_session, peers)

    assert result == {"desired": 1, "removed": 1, "added": 1}
    assert peers.peers == {KEY: "10.66.0.2/32"}
