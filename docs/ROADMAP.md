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
- [x] Launcher-visible installed-app inventory (display name, package ID and installer source) using limited package visibility
- [x] Optional encrypted Android calendar snapshots, including recurrence definitions, using explicit READ_CALENDAR permission
- [x] Calendar browser-side decrypt/preview in the dashboard using the offline recovery kit; keys are not sent to the server
- [ ] Calendar restore, event conflict detection and multi-device merge
- [ ] Separate opt-in CalDAV interoperability service with dedicated credentials/storage and a clear non-E2EE warning; do not expose encrypted Lyd backups as plaintext CalDAV resources
- [x] WorkManager scheduling with network and charging constraints
- [x] User-visible sync progress and result feedback
- [x] Follow Android system light/dark theme


- [x] Add an optional, isolated Radicale CalDAV service with separate storage, htpasswd credentials, owner-only access and loopback-only binding
- [ ] Integrate CalDAV credential provisioning/revocation with Lyd account settings
- [ ] Add an explicit, user-controlled bridge/import/export between CalDAV collections and encrypted Lyd calendar snapshots, with conflict and recovery handling

## Milestone 2 — web dashboard
- [x] Account login using registered credentials and account-scoped authorization (separate from device tokens)
- [x] Device/profile overview, storage usage and backup history
- [x] Browser-side Contacts decryption using the offline recovery kit; keys are not sent to the server
- [x] Configurable server retention per profile/category via `BACKUP_VERSIONS_TO_KEEP`
- [x] Confirmed profile deletion from Android, including server backup cleanup

## Milestone 3 — extended data
- App reinstall assistant using package identifiers and trusted store links
- Investigate SMS/call-log export/import within Android role and F-Droid constraints
- Investigate Seedvault/ROM-specific backup discovery

Photos remain out of scope; Immich is the photo system. Personal data must not be uploaded until client encryption and key recovery are implemented and tested.
