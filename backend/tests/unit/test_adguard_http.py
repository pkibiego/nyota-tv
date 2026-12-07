from nyota_control.adguard.http import HttpAdGuardClient
from nyota_control.config import Settings


class StubAdGuard(HttpAdGuardClient):
    def __init__(self):
        super().__init__(
            Settings(
                env="test",
                adguard_url="http://127.0.0.1:6061",
                adguard_username="nyota",
                adguard_password="secret",
            )
        )
        self.calls = []

    def _request(self, method, path, payload=None):
        self.calls.append((method, path, payload))
        if path == "/control/filtering/status":
            return {"filters": []}
        return {}


def test_allowlist_adds_filter_once_and_refreshes():
    client = StubAdGuard()
    client.apply_allowlist(["example.com"])

    assert client.calls[0] == ("GET", "/control/filtering/status", None)
    assert client.calls[1][0:2] == ("POST", "/control/filtering/add_url")
    assert client.calls[1][2]["url"] == client.filter_url
    assert client.calls[2] == ("POST", "/control/filtering/refresh", {"whitelist": False})
