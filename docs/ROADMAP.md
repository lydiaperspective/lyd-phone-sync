# Roadmap

## Milestone 0 — foundation
- Podman Compose, PostgreSQL, FastAPI
- Bootstrap enrollment and device bearer authentication
- Device-owned named profiles
- Opaque encrypted object upload/download API
- Kotlin/Compose Android starter and permission onboarding

## Milestone 1 — usable synchronization
- Implement client-side authenticated encryption and a documented key recovery/export mechanism before transmitting personal data
- Implement profile list/create and backup upload/download client
- Contacts: user-initiated collector, encrypted snapshot, upload and restore with preview/duplicate handling
- Launcher-visible installed-app inventory using limited package visibility
- WorkManager scheduling, network/battery constraints and sync status

## Milestone 2 — web dashboard
- [ ] Separate human/admin authentication (not reuse device tokens)
- [ ] Device/profile overview, storage usage and backup history
- [ ] Backup retention and deletion controls

## Milestone 3 — extended data
- App reinstall assistant using package identifiers and trusted store links
- Investigate SMS/call-log export/import within Android role and F-Droid constraints
- Investigate Seedvault/ROM-specific backup discovery

Photos remain out of scope; Immich is the photo system. Personal data must not be uploaded until client encryption and key recovery are implemented and tested.
