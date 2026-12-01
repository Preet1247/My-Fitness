# Worker brief — Mi Fitness forensics (Milestone 2)

## Target (VERIFIED)
- APK: `/home/user/mifitness-apk/mifitness-9.8.348i.apk` (outside the repo — never commit it)
- SHA-256 `42958d4589654d9a9317b9b777f0a8b3c2637b8c8b11229308f9aea4143c2a33`
- Package `com.xiaomi.wearable`, versionName 9.8.348i, versionCode 908348, minSdk 26, targetSdk 34
- Signature: APK v2, verifies with `apksigner`; signer cert SHA-256 `b031fe98a4dbb0d4d82661787f25de643182b378e9ef632d8adea75aab58f2d8`, RSA-1024, C=CN.
  Source: APKPure via user's GitHub draft release. Authenticity vs. Xiaomi's key: INFERRED (not yet compared with the phone's installed copy).
- 47,681 classes, 11 dex files, 512+ components (396 activities, 65 services, 36 receivers, 12 providers)
- REA evidence: `docs/REA/evidence/m2-apk-identity.bundle.json` (signature `ev_fc6aa1b9…`, package `ev_6809295b…`)
- Extracted assets (read-only): `/home/user/mifitness-apk/extracted/` (server_config, protos, config, sdk_versions)
- Target wearable: Xiaomi Smart Band 11 (user-stated)

## Notable native libs (arm64-v8a)
Alexa AVS SDK (libAVS*, libAlexa, libjni_alexa4watch), React Native (libreactnativejni, libv8*, assets/plugin_rn_sdk 667 files),
Mapbox (libmapbox-gl, assets/sdk_versions/com.mapbox.android.telemetry), libdevice-encrypt, libdevice-compress, libmiio,
libmicontinuity_sdk, libcentralclient, libjni_xiaomi_sleep_algorithm, libsleep_detect, libsleep_quality, libjni_mi_ecg_algo,
libjni_gps_algo, libtensorflowlite_jni, libbsdiffpatch, libjni_byopus/libopus, libmmkv, libnetproxy, libHealthCare.
`assets/protos/Set.proto` is a secure-element/NFC-payment RPC proto, NOT the band protocol.

## Tools
Use the REA MCP tools (`mcp__rea__*`; load schemas via ToolSearch first): `search_android_classes`, `inspect_android_class`,
`inspect_android_method`, `trace_android_references`, `inspect_android_package` (use `view` for components/manifest),
`trace_application_feature`, `search_guidance`. You may also use `unzip`/`strings`/`grep` on the APK and extracted assets.
Do not re-run the package/signature inspection — use the facts above.
Keep REA output out of your context where possible: page with small limits, write long lists to files.

## Rules
1. Read-only. Never execute the APK. No network fetches.
2. Every finding gets a label: VERIFIED (seen in code/manifest with a citation) / INFERRED / UNKNOWN. Cite class#method, manifest entry, asset path or REA evidence id.
3. Never invent UUIDs, endpoints, packet formats or keys. If not found, say UNKNOWN.
4. No proprietary code in deliverables: describe behaviour in your own words; class/method/field names, constants, UUIDs and short identifiers are fine; no pasted method bodies longer than ~3 lines.
5. Do NOT copy secrets into docs: API keys, private keys, embedded certificates, `assets/api_key.txt` contents — record only that they exist and where.
6. Write only your own assigned output files. Do not edit CLAUDE.md, PROJECT_STATUS.md or other workers' files.
7. End with a short summary (≤ 300 words) of the most important findings and open questions.
