import subprocess

from nyota_control.peers.base import PeerManagerError
from nyota_control.security import validate_wireguard_key


class HelperPeerManager:
    def __init__(self, helper_path: str, runner=subprocess.run):
        self.command = ["sudo", "-n", helper_path]
        self.runner = runner

    def _run(self, args: list[str], capture: bool = False) -> str:
        try:
            result = self.runner(
                [*self.command, *args],
                capture_output=capture,
                text=True,
                timeout=10,
            )
        except (OSError, subprocess.TimeoutExpired) as error:
            raise PeerManagerError(str(error)) from error
        if result.returncode != 0:
            raise PeerManagerError(result.stderr.strip() or "WireGuard helper failed")
        return result.stdout if capture else ""

    def add_peer(self, public_key: str, allowed_ip: str) -> None:
        self._run(["add", validate_wireguard_key(public_key), allowed_ip])

    def remove_peer(self, public_key: str) -> None:
        self._run(["remove", validate_wireguard_key(public_key)])

    def list_peers(self) -> set[str]:
        output = self._run(["list"], capture=True)
        peers = set()
        for line in output.splitlines()[1:]:
            columns = line.split("\t")
            if columns and columns[0]:
                peers.add(columns[0])
        return peers

    def reconcile(self, desired: dict[str, str]) -> None:
        live = self.list_peers()
        for key, allowed_ip in desired.items():
            if key not in live:
                self.add_peer(key, allowed_ip)
        for key in live - set(desired):
            self.remove_peer(key)
