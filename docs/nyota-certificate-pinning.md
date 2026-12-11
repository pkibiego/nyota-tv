# Certificate pinning for the control channel — design, not implemented

The TV talks to `nyota.tands.co.ke` over HTTPS with the platform trust store. Anyone who can
issue a certificate the TV trusts for that name (a compromised public CA, a corporate MITM
appliance, or a user-installed CA) can read the API token and the tunnel config. Pinning
closes that, but a bad pin on the *only* channel that carries protection is worse than no
pin — so the rollout is staged.

## What gets pinned

SPKI hashes of the leaf's public key, not the certificate (a reissue with the same key must
not break the TV). Pins ship in the **backend config document** the device already polls, so
rotation never needs an app release:

```json
{
  "api": {
    "pins_required": false,
    "pins": [
      { "sha256": "base64:…", "not_after": "2027-04-01T00:00:00Z" },
      { "sha256": "base64:…", "not_after": null }
    ]
  }
}
```

`pins` always carries **at least two** entries: the current key and a pre-generated backup.
A config with one pin is rejected by the client, because losing that key would brick
protection on every device at once.

## Rollout

1. **Report only.** The client computes the pin of the observed connection and puts
   `pin_mismatch` + the observed hash into its heartbeat. No enforcement. Two weeks of
   heartbeats across both devices tells us the real chain (including whether any device sits
   behind an ISP that re-issues, which pinning would then break).
2. **Enforce for new pairings.** `pins_required=true` is delivered with the pairing response;
   the client refuses to enrol if the pin does not match. Old devices are untouched.
3. **Enforce for everyone** once step 1 shows zero mismatches on every device.

## Failure behaviour

| Situation | Client behaviour |
| --- | --- |
| Pin matches | normal |
| Pin mismatch but `pins_required=false` | connect, report `pin_mismatch` in the heartbeat |
| Pin mismatch, `pins_required=true` | refuse the connection, keep the last known config, show "Connection is not verified" on the Protection screen, keep retrying |
| No pin configured | fall back to platform trust (current behaviour) |

Refusing must never stop the *tunnel*: an unreachable control plane leaves the existing
WireGuard config running, so the TV stays protected while the API is unreachable.

## Where it goes in the code

`protection/net/NyotaApi.kt` builds its connection; the client would gain a
`PinVerifier` invoked on the established socket chain. Both are JVM testable if the verifier
takes the chain as input:

```kotlin
object PinVerifier {
    fun verify(chain: List<ByteArray>, pins: List<Pin>, required: Boolean): Result
}
```

Unit tests: exact match, backup match, mismatch while optional, mismatch while required,
empty pin list, expired `not_after` ignored.

## Open questions

- Rotating both pins at once (key compromise) requires an app update or a re-pair; that is
  accepted and should be written into the runbook when this is implemented.
- Whether to pin the *DNS* path too: DNS runs inside WireGuard, so it is already
  cryptographically authenticated by the tunnel keys, not by TLS.
