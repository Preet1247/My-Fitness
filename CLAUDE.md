# CLAUDE.md — Privacy-first wearable companion (Mi Fitness reconstruction)

## Rules
- Original Mi Fitness app on the user's phone is the reference. Never uninstall, modify, disable or clear its data.
- Never write to the wearable (firmware, settings) until a read-only operation for that device is VERIFIED.
- No bypass of authentication, firmware signatures, DRM or access controls.
- No copying of proprietary code, branding or assets. Independent implementation only.
- Get the user's approval before installing software or changing shared configuration (REA setup, MCP config).
- No personal health data in reports or commits. Device serials/MACs are redacted in docs.

## Evidence labels
Every finding is tagged VERIFIED / OBSERVED / INFERRED / UNKNOWN / BLOCKED and cites its source
(REA evidence id, file path, class#method, or capture file). Never invent endpoints, UUIDs or packets.

## Layout
- `docs/REA/` — raw and summarised REA evidence. Large outputs go to files, not chat.
- `docs/REA/FEATURE_INVESTIGATION/` — one report per feature.
- `PROJECT_STATUS.md` — updated after every milestone.
- `release/` — shipped APKs (force-added; `*.apk` is gitignored), `SHA256SUMS.txt`, build report `README.md`.
- Quality docs: `docs/{TEST_RESULTS,SECURITY_AUDIT,PRIVACY_VERIFICATION,PERFORMANCE_REPORT,RELEASE_NOTES,ROADMAP,KNOWN_LIMITATIONS}.md`.

## Build
`ANDROID_HOME=/opt/android-sdk ./gradlew --offline test assembleOfflineDebug` must pass before any merge. Never add a
release signing key to the repo; the user owns it. Report only measured performance numbers.
