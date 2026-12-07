import subprocess

import pytest

from nyota_control.peers.wg_cli import WgCliPeerManager

KEY = "MDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDA="


class FakeRunner:
    def __init__(self):
        self.calls = []

    def __call__(self, args, **kwargs):
        self.calls.append(args)
        return subprocess.CompletedProcess(args, 0, stdout="", stderr="")


def test_add_and_remove_use_argument_arrays():
    runner = FakeRunner()
    manager = WgCliPeerManager("wg-nyota", runner=runner)

    manager.add_peer(KEY, "10.66.0.2/32")
    manager.remove_peer(KEY)

    assert runner.calls == [
        ["wg", "set", "wg-nyota", "peer", KEY, "allowed-ips", "10.66.0.2/32"],
        ["wg", "set", "wg-nyota", "peer", KEY, "remove"],
    ]


def test_invalid_interface_and_key_are_rejected():
    with pytest.raises(ValueError):
        WgCliPeerManager("wg0; rm -rf /", runner=FakeRunner())
    with pytest.raises(ValueError):
        WgCliPeerManager("wg-nyota", runner=FakeRunner()).add_peer("bad", "10.66.0.2/32")
