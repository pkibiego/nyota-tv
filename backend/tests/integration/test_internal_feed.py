from nyota_control.db.models import AdminUser, AllowlistEntry
from nyota_control.security import hash_password


def test_allowlist_feed_contains_exception_rules(client, db_session):
    admin = AdminUser(
        username="owner",
        password_hash=hash_password("correct horse"),
        role="owner",
    )
    db_session.add(admin)
    db_session.flush()
    db_session.add(
        AllowlistEntry(
            domain="example.com",
            reason="School portal",
            created_by_admin_id=admin.id,
        )
    )
    db_session.commit()

    response = client.get("/internal/allowlist.txt")
    assert response.status_code == 200
    assert "@@||example.com^" in response.text
