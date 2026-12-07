import subprocess
import sys
from pathlib import Path

from nyota_control.peers.helper import HelperPeerManager

KEY = "MDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDA="


class Runner:
    def __init__(self, stdout=""):
        self.calls = []
        self.stdout = stdout

    def __call__(self, args, **kwargs):
        self.calls.append(args)
        return subprocess.CompletedProcess(args, 0, stdout=self.stdout, stderr="")


def test_helper_uses_argument_arrays():
    runner = Runner()
    manager = HelperPeerManager("/usr/local/libexec/nyota-wg-helper", runner=runner)

    manager.add_peer(KEY, "10.67.0.2/32")
    manager.remove_peer(KEY)

    assert runner.calls[0] == [
        "sudo",
        "-n",
        "/usr/local/libexec/nyota-wg-helper",
        "add",
        KEY,
        "10.67.0.2/32",
    ]
    assert runner.calls[1][-2:] == ["remove", KEY]


def test_list_parses_sanitized_peer_keys():
    manager = HelperPeerManager(
        "/usr/local/libexec/nyota-wg-helper",
        runner=Runner(stdout="peer-one\npeer-two\n"),
    )
    assert manager.list_peers() == {"peer-one", "peer-two"}


def test_helper_rejects_out_of_subnet_and_broadcast_addresses():
    helper = Path(__file__).parents[2] / "deploy" / "nyota-wg-helper"
    for allowed_ip in ("0.0.0.0/0", "10.0.0.2/32", "10.67.0.1/32", "10.67.0.2/24"):
        result = subprocess.run(
            [sys.executable, str(helper), "add", KEY, allowed_ip],
            capture_output=True,
            text=True,
        )
        assert result.returncode == 64, allowed_ip
