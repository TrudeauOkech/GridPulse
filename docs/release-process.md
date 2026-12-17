# Android release process

How a change gets from a merged pull request to every phone, and how we back out when it goes wrong.

> **Status.** The tracks, checklist and halt criteria apply now. Three pieces are designed here but not built yet: the `/v1/config` endpoint for feature flags and the minimum supported version, sending the app version with every request, and crash reporting in the app. They are the next items on the backlog.

## Versioning

* `versionName` follows `MAJOR.MINOR.PATCH`. Patch releases fix bugs only. Minor releases add features behind flags. Major releases are for breaking changes to the API contract or to stored data.
* `versionCode` increases by one for every build uploaded to Play. It never goes down, even for a hotfix.
* Each release is tagged in Git as `android-v<versionName>`. The backend is tagged separately (`backend-v<version>`), because they ship on different schedules.

## Cadence

* A release train leaves every two weeks from `main`. Whatever is merged and behind a flag goes; nothing waits for a feature.
* Hotfixes can leave at any time, cut from the release tag, not from `main`.

## Tracks and staged rollout

| Stage | Who gets it | Minimum time | Move on when |
|---|---|---|---|
| Internal testing | The team and QA | Same day | Release checklist below passes |
| Closed testing | Around 50 field testers on a mix of Samsung, Tecno, Infinix and Xiaomi phones | 2 days | No new crash clusters, outage reports still arriving |
| Production 5% | Random 5% of users | 24 hours | Crash-free users at or above 99.5%, no ANR spike |
| Production 20% | | 24 hours | Same |
| Production 50% | | 24 hours | Same |
| Production 100% | Everyone | | |

The release owner checks the dashboards before every step up and writes the numbers in the release ticket. Two people never assume the other one checked.

## Halt criteria

Halt the rollout in Play Console straight away if any of these happen at any stage:

* Crash-free users drop below 99.5%, or a single new crash affects more than 0.2% of sessions.
* ANR rate goes above 0.47% (Play's bad-behaviour threshold).
* The backend sees a drop of more than 20% in heartbeats from the new version compared with the old one. This is the most important one for GridPulse: an app that silently stops monitoring doesn't crash, it just goes quiet.
* Any report of the app draining battery or keeping the phone awake.

## Rollback

Play cannot roll a user back to an older APK. "Rollback" on Android means:

1. **Halt** the staged rollout so no new users get the bad build.
2. **Turn off** the feature flag for the broken feature if the problem is behind one. This takes effect on the next config fetch, without a new build.
3. **Ship a fix forward** as a hotfix with a higher `versionCode`, through the same tracks but with shorter waits (internal, then 20%, then 100%).
4. If phones already on the bad build are sending bad data, the backend can reject requests from that `versionName` until users update. This is why every request carries the app version.

## Feature flags

* New behaviour ships dark, behind a flag that is off by default, and is turned on gradually after the build is at 100%.
* Flags come from the backend (`/v1/config`) and are cached on the phone, so the app works offline with the last known values.
* Each flag has an owner and a removal date. A flag that has been fully on for two release trains gets deleted, together with the old code path.
* Kill switches exist for anything that runs in the background: the monitoring service, the heartbeat worker and event upload. If one of them misbehaves in the field we can turn it off for everyone in minutes.

## Minimum supported version

The backend can mark versions as unsupported. Phones on an unsupported version get a prompt to update and stop sending events. We use this only when old versions send data that would corrupt detection, never to push upgrades for their own sake.

## Crash and health monitoring

| Signal | Source | Watched by |
|---|---|---|
| Crashes and ANRs | Play Console vitals and a crash reporter | Release owner during rollout |
| Heartbeats per app version | Backend metrics | Release owner during rollout, alert afterwards |
| Upload retries and failures | WorkManager results logged on the phone and server-side 4xx and 5xx counts | On-call |
| Battery and wake locks | Play Console vitals | Release owner |

## Release checklist

Run on the internal build before it moves to closed testing:

- [ ] CI green on the release commit, including unit tests and lint
- [ ] `versionCode` and `versionName` bumped, release tagged
- [ ] Fresh install on Android 8, 12 and the latest version: permissions flow works, area is set
- [ ] Upgrade from the previous production build: monitoring is still on, no data lost
- [ ] Power cut test with a real router (see [QA strategy](qa-strategy.md)): loss and restore both reach the server
- [ ] Unplug with Wi-Fi still up is ignored
- [ ] Phone offline during the cut: events arrive once data is back, no duplicates on the server
- [ ] App survives 12 hours in the background on a Tecno or Infinix phone with battery saver on
- [ ] New flags default to off, kill switches tested
- [ ] Release notes written in plain language
- [ ] Play Console pre-launch report reviewed

## Who signs off

The tech lead signs off every release. Work from contributors outside the core team goes through the same pull request review and the same checklist; nobody ships to production without that sign-off.
