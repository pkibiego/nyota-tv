import ipaddress
import subprocess

from nyota_control.peers.base import PeerManagerError
from nyota_control.security import validate_interface_name, validate_wireguard_key


class WgCliPeerManager:
    def __init__(self, interface: str, runner=subprocess.run):
        self.interface = validate_interface_name(interface)
        self.runner = runner

    def _run(self, args: list[str]) -> subprocess.CompletedProcess:
        try:
            result = self.runner(args, capture_output=True, text=True, timeout=10)
        except (OSError, subprocess.TimeoutExpired) as error:
            raise PeerManagerError(str(error)) from error
        if result.returncode != 0:
            raise PeerManagerError(result.stderr.strip() or "wg command failed")
        return result

    def _validate_allowed_ip(self, allowed_ip: str) -> str:
        try:
            ipaddress.ip_interface(allowed_ip)
        except ValueError as error:
            raise ValueError("Invalid allowed IP") from error
        return allowed_ip

    def add_peer(self, public_key: str, allowed_ip: str) -> None:
        key = validate_wireguard_key(public_key)
        allowed = self._validate_allowed_ip(allowed_ip)
        self._run(["wg", "set", self.interface, "peer", key, "allowed-ips", allowed])

    def remove_peer(self, public_key: str) -> None:
        key = validate_wireguard_key(public_key)
        self._run(["wg", "set", self.interface, "peer", key, "remove"])

    def list_peers(self) -> set[str]:
        result = self._run(["wg", "show", self.interface, "dump"])
        peers = set()
        for line in result.stdout.splitlines()[1:]:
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
