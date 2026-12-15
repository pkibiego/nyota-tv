# DNS fail-open, and what a user actually sees

Nyota's tunnel carries **DNS only**. Everything else — video, app traffic — stays on the
normal network path by design. The consequence is that DNS filtering is exactly as strong
as the tunnel: when the tunnel is down, lookups leave the TV through the ISP resolver,
unfiltered.

That behaviour is deliberate (it keeps streaming working when the tunnel cannot come up),
but it must never be silent. What the app now does:

| Situation | Protection screen | Status chip | Notification |
| --- | --- | --- | --- |
| Tunnel connected | no extra row | `● Connected` | `Connected · DNS Connected` |
| Tunnel down, device paired | *"DNS is not being filtered: while the tunnel is down, lookups go to your ISP."* | `● Disconnected` | `Tunnel down — DNS is not filtered` |
| Private DNS set to Hostname / Automatic | *"Private DNS is set to `<name>` / Automatic, which can bypass Nyota's resolver."* | `● Connected · Private DNS` | unchanged |
| Not paired | setup flow | `● Not set up` | none |

Private DNS matters because Android answers lookups inside the system resolver: with
`private_dns_mode=hostname` traffic to the named resolver is encrypted to that host and
`opportunistic` may upgrade to DoT, either of which skips the tunnel's resolver.

## Why not lockdown / always-on?

Enabling VPN lockdown (or `always-on` in Android settings) would make a down tunnel fail
closed — no DNS at all when Nyota is unreachable, so apps break rather than leak. That is
the right choice for a corporate device and the wrong default for a living-room TV that
someone else may be watching.

If we ever offer it, the shape would be: an explicit "block traffic if protection drops"
toggle in the Protection section, off by default, with the trade-off stated on the toggle
("apps will have no internet while the tunnel is down"). Not implemented.


## Public AdGuard DNS mode

Fresh installs default to Public AdGuard DNS (`94.140.14.14` / `94.140.15.15`) through a
local DNS-only VpnService relay. The same honesty rules apply:

- Protection screen rows are **DNS relay**, **AdGuard DNS** and **Mode** ("Public AdGuard
  DNS"). DNS is only shown as verified after a probe through the protected upstream path
  succeeds within the freshness window; relayed queries also refresh the verification time.
- If the relay stops or verification fails, the outcome card moves to *"DNS protection
  needs attention"* (warning/error tone) rather than green.
- The failure states that can leak lookups (error, conflict, permission required,
  reconnecting) show *"DNS is not being filtered: while protection is off, lookups go to
  your ISP."*
- Notifications read `AdGuard DNS · Connected` or `DNS is not filtered — protection is off`.
- Private DNS / app-level encrypted DNS can still bypass the relay; the same warning and
  status-chip suffix apply in both modes.
