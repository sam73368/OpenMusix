# OpenMusix agent testers

This branch holds the AI testers of OpenMusix, taken from
[mobile-agent-testers](https://github.com/pierridotite/mobile-agent-testers) by Pierre Raffalli
(MIT license, see LICENSE and NOTICE). Each tester is a Claude Code agent driving an Android
emulator or an iOS Simulator on GitHub Actions and writing a bug report with screenshots.

- Workflow: `.github/workflows/agent-testers.yml` (dispatch it with `ref=agent-testers`).
- Android app: the newest `app-gms-mobile-universal-nightly.apk` release (`scripts/openmusix/android.sh`).
- iOS app: the `ios/` folder of `main` built for the Simulator (`scripts/openmusix/ios.sh`).
- Brief: `briefs/openmusix.md` (search and play an album, immersive player and lyrics).
- Secret needed: `CLAUDE_CODE_OAUTH_TOKEN` (from `claude setup-token`) or `ANTHROPIC_API_KEY`.
- Reports are encrypted with `results_public.pem`; decrypt with `scripts/collect.sh <run id>`.
