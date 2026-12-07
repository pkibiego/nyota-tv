import subprocess

from nyota_control.peers.helper import HelperPeerManager

KEY = "MDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDA="


class Runner:
    def __init__(self):
        self.calls = []

    def __call__(self, args, **kwargs):
        self.calls.append(args)
        return subprocess.CompletedProcess(args, 0, stdout="wg-nyota\tpublic\n", stderr="")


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
