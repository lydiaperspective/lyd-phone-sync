# Roadmap

## Milestone 0 — foundation
- [x] Podman Compose, PostgreSQL, FastAPI
- [x] Account login, device enrollment and device-owned profiles
- [x] Opaque encrypted object upload/download API
- [x] Android secure session storage and permission onboarding

## Milestone 1 — secure usable synchronization
- [x] Add Android AES-256-GCM payload encryption primitive with category/version authenticated data
- [x] Add offline recovery-bundle wrapping and recovery tests
- [ ] Integrate data-key lifecycle into Android Keystore-backed storage and user-visible recovery export/import
- [ ] Verify recovery on a fresh installation before enabling personal-data upload
- [ ] Implement profile backup upload/download client
- [ ] Contacts: user-initiated collector, encrypted snapshot, upload and restore with preview/duplicate handling
- [ ] Launcher-visible installed-app inventory using limited package visibility
- [ ] WorkManager scheduling, network/battery constraints and sync status

## Milestone 2 — web dashboard
- [ ] Separate human/admin authentication (not reuse device tokens)
- [ ] Device/profile overview, storage usage and backup history
- [ ] Backup retention and deletion controls

## Milestone 3 — extended data
- [ ] App reinstall assistant using package identifiers and trusted store links
- [ ] Investigate SMS/call-log export/import within Android role and F-Droid constraints
- [ ] Investigate Seedvault/ROM-specific backup discovery

Photos remain out of scope; Immich is the photo system. Personal data must not be uploaded until the complete key lifecycle, recovery UI and end-to-end restore flow are implemented and tested.
