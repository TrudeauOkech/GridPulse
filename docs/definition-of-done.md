# Definition of Done

A change is done when all of these are true. Not when the code is written.

## Every change

- [ ] Merged to `main` through a pull request with at least one approving review
- [ ] CI is green: build, unit tests, integration tests and the coverage gate
- [ ] New behaviour has tests that would fail without the change
- [ ] No secrets, keys or personal data in code, config or logs
- [ ] Logs and metrics are enough to tell from production whether it works

## Changes to the API

- [ ] OpenAPI annotations updated, and `/docs` shows the change correctly
- [ ] Old app versions still work, or the pull request says which versions break and why that's acceptable
- [ ] Error responses use the standard problem format with a clear message
- [ ] Retried requests are safe (idempotent) or the pull request explains why they don't need to be

## Changes to the Android app

- [ ] Works offline or degrades clearly; nothing is lost when the network is gone
- [ ] Tested on a real device from the [QA device list](qa-strategy.md#the-layers) if it touches background work, permissions or networking
- [ ] New behaviour is behind a feature flag that defaults to off (once `/v1/config` exists; see the [release process](release-process.md))
- [ ] Strings are in `strings.xml`, not hard-coded

## Significant design changes

- [ ] A decision record in `docs/decisions` explains the options and why this one was chosen
- [ ] The [runbook](runbook.md) is updated if operations change (new config, new failure mode, new alert)

## Feature complete

- [ ] Product owner has seen it working
- [ ] Release notes line written
- [ ] Flag rollout plan agreed (who turns it on, when, and what we watch)
