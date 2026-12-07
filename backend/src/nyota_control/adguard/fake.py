class FakeAdGuardClient:
    def __init__(self):
        self.healthy = True
        self.stats = {
            "queries": 100,
            "blocked": 30,
            "block_rate": 0.3,
        }

    def health(self) -> bool:
        return self.healthy

    def statistics(self) -> dict:
        return dict(self.stats)

    def filtering_status(self) -> dict:
        return {"enabled": True}


class NullAdGuardClient:
    def health(self) -> bool:
        return False

    def statistics(self) -> dict:
        return {}

    def filtering_status(self) -> dict:
        return {}
