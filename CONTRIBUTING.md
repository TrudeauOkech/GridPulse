# Contributing

Thanks for helping. This page explains how changes get into GridPulse. The same rules apply to everyone, including the maintainers.

## Branching

We use trunk-based development.

* `main` is always releasable. Nobody pushes to it directly.
* Work on a short-lived branch named `<type>/<short-description>`, for example `feat/min-app-version` or `fix/duplicate-restore`. Keep branches to a few days at most.
* Unfinished features are merged behind a feature flag rather than kept on a long-running branch.
* Releases are tags on `main` (`android-v1.4.0`, `backend-v0.9.0`). Hotfix branches are cut from a tag and merged back into `main`.

## Commits

Write commit messages that say what changed and why, in the imperative: `Ignore unplugs when Wi-Fi stays up`. Squash fixup commits before merging.

## Pull requests

* One change per pull request. Small pull requests get reviewed faster and better.
* Fill in the template: what changed, why, how it was tested, and what to watch after release.
* CI must be green before review: build, tests and the coverage gate.
* At least one approving review from a code owner (see `.github/CODEOWNERS`) is required to merge. While the project has one maintainer, GitHub can't enforce this, because nobody can approve their own pull request. Until then, branch protection on `main` requires a pull request and green CI, and the maintainer reviews their own changes against the Definition of Done.
* Changes to the API, the database schema or detection rules need a decision record or an update to an existing one.

## What reviewers look for

Reviewers check the [Definition of Done](docs/definition-of-done.md), and in particular:

* **Correctness under failure.** What happens when the network drops, the request is retried, events arrive out of order, or the database is slow?
* **Tests that prove the change.** Does a test fail without it?
* **API compatibility.** Will an app from the last six months still work?
* **Android background behaviour.** Does it respect Doze, battery restrictions and the foreground service rules? Is new background work scheduled through WorkManager?
* **Privacy.** Does any new data leave the phone? Is it needed?
* **Simplicity.** Is there a smaller change that does the same job?

Review comments are about the code, never the person. If a review blocks a merge, the reviewer says exactly what needs to change.

## Running things locally

See the [README](README.md). In short: `docker compose up -d`, then `./gradlew check` in `backend/` and `./gradlew testDebugUnitTest` in `android/`.

## Security

Never commit secrets. Report vulnerabilities privately as described in [SECURITY.md](SECURITY.md), not in a public issue.
