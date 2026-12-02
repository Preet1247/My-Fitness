# Offline flavor: permission check (Milestone 5/6 skeleton)

Command: `aapt2 dump permissions app/build/outputs/apk/offline/debug/app-offline-debug.apk` (build-tools 35.0.0).
Status: VERIFIED (build output, debug APK). No `android.permission.INTERNET` in the offline APK.

```
package: org.openband.companion
uses-permission: name='android.permission.BLUETOOTH_SCAN' usesPermissionFlags='neverForLocation'
uses-permission: name='android.permission.BLUETOOTH_CONNECT'
uses-permission: name='android.permission.BLUETOOTH' maxSdkVersion='30'
uses-permission: name='android.permission.BLUETOOTH_ADMIN' maxSdkVersion='30'
uses-permission: name='android.permission.ACCESS_FINE_LOCATION' maxSdkVersion='30'
permission: org.openband.companion.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION
uses-permission: name='org.openband.companion.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION'
```

The `online` flavor adds only `android.permission.INTERNET`. The offline dex contains no `HttpUrlConnectionGateway`
(`:core:network` is `onlineImplementation` only); the online dex does.

## Update 2026-12-02 — after Backup & restore (WorkManager)
PM re-check with `aapt2 dump permissions`: still **no `android.permission.INTERNET`**. Added by `androidx.work` for scheduled local backups:
`WAKE_LOCK`, `ACCESS_NETWORK_STATE` (constraint tracking only, cannot open connections), `RECEIVE_BOOT_COMPLETED` (reschedule after reboot), `FOREGROUND_SERVICE`.
