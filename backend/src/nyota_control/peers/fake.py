class FakePeerManager:
    def __init__(self):
        self.peers: dict[str, str] = {}

    def add_peer(self, public_key: str, allowed_ip: str) -> None:
        self.peers[public_key] = allowed_ip

    def remove_peer(self, public_key: str) -> None:
        self.peers.pop(public_key, None)

    def list_peers(self) -> set[str]:
        return set(self.peers)

    def reconcile(self, desired: dict[str, str]) -> None:
        self.peers = dict(desired)
