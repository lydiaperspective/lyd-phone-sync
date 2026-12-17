# Roadmap

## Milestone 0 — foundation (this commit series)
- Podman Compose, PostgreSQL, FastAPI
- Bootstrap enrollment and device bearer authentication
- Device-owned named profiles
- Opaque encrypted object upload/download API
- Kotlin/Compose Android starter

## Milestone 1 — usable synchronization
- Implement Android enrollment and secure device-token storage with Android Keystore
- Implement client-side authenticated encryption and a documented key recovery/export mechanism
- Implement profile list/create and backup upload/download client
- Add contacts export after runtime permission grant
- Add launcher-visible installed-app inventory
- Add WorkManager scheduling and sync status

## Milestone 2 — web dashboard
- Separate human/admin authentication (not reuse device tokens)
- Device/profile overview, storage usage and backup history
- Backup retention and deletion controls

## Milestone 3 — restoration and extended data
- Contacts restore with preview and duplicate handling
- App reinstall assistant using package identifiers and trusted store links
- Investigate SMS/call-log export/import within Android role and F-Droid constraints
- Investigate Seedvault/ROM-specific backup discovery

Photos remain out of scope; Immich is the photo system.
