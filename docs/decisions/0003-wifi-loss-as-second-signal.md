# 0003 Wi-Fi loss as the second signal

**Status:** accepted

## Context

Android tells an app when a charger is connected or disconnected. On its own that is a weak signal: people unplug phones all the time. Without a second signal the server would have to rely entirely on many phones agreeing, and a whole street unplugging phones on the way out in the morning would look like an outage.

## Decision

The app treats Wi-Fi as the second signal. A home router has no battery, so a real power cut takes the Wi-Fi network down a few seconds after charging stops. The rules live in `OutageDetector`:

* Unplug followed by the Wi-Fi network disappearing within 45 seconds: high confidence (weight 1.0).
* Unplug with Wi-Fi still up after 45 seconds: ignored.
* Unplug while not on Wi-Fi: low confidence (weight 0.5).
* Wi-Fi lost up to 10 seconds before the unplug event: high confidence, to cover broadcast ordering.

A demo mode skips the Wi-Fi check, because during a presentation the venue Wi-Fi will not go down.

## Consequences

* Most manual unplugs never reach the server.
* Homes with a router on a UPS are missed. That is acceptable: the system only needs some phones in an area to see the cut.
* The detector is plain Kotlin with an injected clock and scheduler, so all of these rules are unit tested off-device.
