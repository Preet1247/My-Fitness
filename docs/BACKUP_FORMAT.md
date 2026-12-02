# OpenBand backup format (`.obk`, version 1)

Evidence label: this is OpenBand's own format (not derived from any vendor app). Status: VERIFIED by JVM unit tests
(`core/backup/src/test`), not yet exercised on a device (UNKNOWN: SAF provider behaviour on specific phones).

## Container

All integers big-endian.

| Offset | Size | Field |
|---|---|---|
| 0 | 4 | magic `OBK1` (`4F 42 4B 31`) |
| 4 | 2 | formatVersion (`1`) |
| 6 | 4 | headerLength N (1..65536) |
| 10 | N | header, UTF-8 JSON (plaintext) |
| 10+N | rest | AES-256-GCM ciphertext followed by the 16-byte tag |

Header JSON:

```json
{"formatVersion":1,"appVersion":"0.1.0-pre-alpha","createdAtUtc":"2026-12-01T10:15:00Z","schemaVersion":1,
 "recordCounts":{"devices":1,"steps":1200,"...":0},
 "kdf":{"algorithm":"PBKDF2WithHmacSHA256","iterations":310000,"salt":"<base64, 16 bytes>"},
 "cipher":{"algorithm":"AES-256-GCM","nonce":"<base64, 12 bytes>","compression":"gzip"}}
```

The header holds counts and times only, no health values and no identifiers.

## Cryptography

- Key: PBKDF2-HMAC-SHA256 (JCA `PBKDF2WithHmacSHA256`), password as UTF-16 chars, 16-byte random salt, **310,000 iterations**, 32-byte output. Readers reject files with fewer than 310,000 or more than 10,000,000 iterations.
- Cipher: AES-256-GCM, 12-byte random nonce (fresh for every file), 128-bit tag.
- **AAD = bytes 0 .. 10+N-1** (magic, version, length, header JSON), so any change to the header fails authentication.
- Plaintext = gzip of the JSON of `ExportBundle` (`"format":"openband-export"`, `"version":1`; the same model as the JSON export in `:core:database`). Decompressed size is capped at 256 MiB.
- Header values are shown to the user only after the tag verified. A wrong password and a modified file give the same error (GCM cannot tell them apart).
- Neither the password nor the key is ever logged, written to disk, or sent anywhere.

## Version rules

- `formatVersion` != 1 -> "unsupported version", nothing changed.
- `schemaVersion` greater than the app's database schema -> refused ("made by a newer app").

## Restore

Decrypt and decode first (no database writes), show date/app version/record counts, ask for confirmation, then
`DataVault.replaceAll` deletes and re-inserts every table inside one Room transaction (all-or-nothing). Row ids are kept.

## Automatic backups

The user sets a password once. The derived key, its salt and iteration count are wrapped with a non-exportable
Android Keystore AES-GCM key (`openband_autobackup_wrap_v1`) and stored in `noBackupFilesDir/auto_backup_key.bin`.
Scheduled files reuse that key and salt with a fresh nonce each time, so they restore with the password alone
(the header carries salt and iterations). The password is not stored. If the Keystore key is lost (device reset),
auto-backup reports "key missing" and asks for the password again; existing files stay restorable with the password.
Keystore-wrapped keys are not portable: that is intentional.

Retention: after a successful write, only files named `openband-backup-*.obk` in the chosen folder are candidates;
all but the newest N (default 7; sorted by modified time, then name) are deleted. Other files are never touched.
Default file name: `openband-backup-YYYYMMDD-HHmm.obk`.

## Android cloud backup

Stays disabled: manifest has `allowBackup="false"`, `fullBackupContent="false"` and `dataExtractionRules`.
`res/xml/data_extraction_rules.xml` excludes `root`, `file`, `database`, `sharedpref` and `external` for both
`<cloud-backup>` and `<device-transfer>` (checked, unchanged). The new preferences and key blob are covered by those rules.
