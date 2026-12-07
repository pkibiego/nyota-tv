import time

from nyota_control.adguard.base import AdGuardUnavailable


class FakeAdGuardClient:
    def __init__(self):
        self.healthy = True
        self.stats = {"queries": 100, "blocked": 30, "block_rate": 0.3}
        self.allowlist: list[str] = []
        self.queries: list[dict] = [
            {"domain": "ads.example", "status": "blocked", "timestamp": int(time.time())}
        ]

    def health(self) -> bool:
        return self.healthy

    def statistics(self) -> dict:
        return dict(self.stats)

    def filtering_status(self) -> dict:
        return {"enabled": True}

    def apply_allowlist(self, domains: list[str]) -> None:
        self.allowlist = list(domains)

    def recent_queries(self, since_epoch: int, limit: int) -> list[dict]:
        return [query for query in self.queries if query["timestamp"] >= since_epoch][:limit]

    def clear_query_log(self) -> None:
        self.queries = []


class NullAdGuardClient:
    def health(self) -> bool:
        return False

    def statistics(self) -> dict:
        return {}

    def filtering_status(self) -> dict:
        return {}

    def apply_allowlist(self, domains: list[str]) -> None:
        raise AdGuardUnavailable("AdGuard is not configured")

    def recent_queries(self, since_epoch: int, limit: int) -> list[dict]:
        raise AdGuardUnavailable("AdGuard is not configured")

    def clear_query_log(self) -> None:
        raise AdGuardUnavailable("AdGuard is not configured")
