# Security Policy

Thank you for helping keep ARVIO and the people who use it safe.

## Report a vulnerability privately

**Please do not open a public issue, pull request, Discussion or Discord post for a security problem.** A public report puts users at risk before a fix is out.

Use one of these instead:

1. **Email.** Write to **arvio.app@gmail.com** with the subject **Security report - ARVIO**.
2. **GitHub private report.** Open the [Security tab](https://github.com/ProdigyV21/ARVIO/security/advisories/new) and choose **Report a vulnerability**. Only the maintainers can see it.

Not sure whether something is a security problem? Report it privately anyway.

## What to include

- The part affected: Android app, web app, `auth.arvio.tv`, `resolve.arvio.tv`, or a file in this repository.
- The version, release tag or commit you looked at.
- Steps to reproduce, or the file and lines and what goes wrong.
- What an attacker could do with it.
- A suggested fix, if you have one.

**Never send real passwords, API keys, tokens or private playlist URLs.** Use test accounts and redact logs and screenshots.

## What to expect

- We confirm that we received your report within **3 working days**.
- We tell you whether we can reproduce it, and what we plan to do, within **10 working days**.
- We keep you updated until it is fixed, and tell you when the fix is released.
- We credit you in the release notes and advisory if you want that. Say so in your report, or ask to stay anonymous.

ARVIO is a small open-source project. There is no paid bug bounty.

## Supported versions

| Version | Security fixes |
| --- | --- |
| Latest release (Google Play and GitHub) | Yes |
| `main` branch | Yes |
| Older releases | No. Please update first. |

The hosted services (`arvio.tv`, `auth.arvio.tv`, `resolve.arvio.tv` and the hosted web app) always run the current version.

## In scope

- The Android app in `app/`, including the sideload and Play builds.
- The web app in `web/`, hosted or self-hosted with the documented setup.
- The account, sync and Premium backend in `netlify-auth-site/`.
- The worker in `resolver-worker/`.
- Build and release workflows in `.github/workflows/`.

Examples of what we want to hear about: reading or changing another account's data, signing in as someone else, getting Premium without paying, running script on an `arvio.tv` address, running code in the app from the network, leaks of tokens or credentials, and ways to make ARVIO's servers fetch or relay things they should not.

## Out of scope

- Third-party services ARVIO connects to (TMDB, Trakt, SIMKL, MDBList, Plex, Emby, Jellyfin, Telegram, debrid and playlist providers). Report those to their owners.
- Add-ons, plugins, playlists and collections that a user chose to install. They are third-party content. A way to install or change one **without** the user's choice is in scope.
- A self-hosted web app that was put on the internet without the steps in the [self-hosting guide](web/docs/SELF-HOSTING.md), or with `ALLOW_PRIVATE_PROXY=true` and no authentication.
- Problems that need a rooted device, physical access to an unlocked device, or malware already on it.
- Reports from automated scanners with no working example, missing security headers with no shown impact, and version or banner disclosure.
- Copyright concerns: see [COPYRIGHT.md](COPYRIGHT.md). Privacy requests: see [PRIVACY.md](PRIVACY.md).

## Rules for testing

We will not take legal action against, or ban, anyone who follows these rules in good faith.

- Test only with your own accounts and your own data. If you reach someone else's data by accident, stop, do not keep it, and tell us.
- No denial-of-service, load testing, spam or mass sign-ups against the hosted services. Prove the problem with the smallest test that shows it.
- No social engineering of maintainers, contributors or users.
- Do not use a finding beyond what is needed to show that it exists.
- Give us reasonable time to fix a problem before you publish details. We aim for a fix within **90 days** and will agree a date with you.

## Disclosure

When a fix is released, we publish a GitHub Security Advisory for anything that affected users, with credit to the reporter. Fixes are also listed in the [changelog](CHANGELOG.md).
