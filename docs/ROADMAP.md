# Roadmap

## Milestone 0 — foundation
- Podman Compose, PostgreSQL, FastAPI
- Bootstrap enrollment and device bearer authentication
- Device-owned named profiles
- Opaque encrypted object upload/download API
- Kotlin/Compose Android starter and permission onboarding

## Milestone 1 — usable synchronization
- [x] Implement client-side AES-GCM encryption and recovery-kit generation for contacts backup
- Implement profile list/create and backup upload/download client
- [x] Contacts: encrypted snapshot upload, manual sync, and WorkManager background scheduling
- [x] Contacts: encrypted local file export and user-confirmed restore on the same installation
- [ ] Contacts: server download/restore, recovery-kit import on a fresh installation, and duplicate handling
- Launcher-visible installed-app inventory using limited package visibility
- [x] WorkManager scheduling with network and charging constraints
- [ ] User-visible background sync history and result reporting
- [x] Follow Android system light/dark theme

## Milestone 2 — web dashboard
- [ ] Separate human/admin authentication (not reuse device tokens)
- [ ] Device/profile overview, storage usage and backup history
- [ ] Backup retention and deletion controls

## Milestone 3 — extended data
- App reinstall assistant using package identifiers and trusted store links
- Investigate SMS/call-log export/import within Android role and F-Droid constraints
- Investigate Seedvault/ROM-specific backup discovery

Photos remain out of scope; Immich is the photo system. Personal data must not be uploaded until client encryption and key recovery are implemented and tested.
