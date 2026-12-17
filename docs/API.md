# API reference

Base path: `/api/v1`. All endpoints except health and enrollment require `Authorization: Bearer <device-token>`.

- `GET /health` — health check.
- `POST /api/v1/devices/enroll` — bootstrap enrollment; accepts `enrollment_token`, `device_name`, `model`, and `android_version`. Returns a device ID and one-time device token.
- `GET /api/v1/profiles` — list profiles belonging to the authenticated device.
- `POST /api/v1/profiles` — create a profile with `{ "name": "Pixel 10" }`.
- `GET /api/v1/profiles/{profile_id}/backups` — list backup metadata.
- `PUT /api/v1/profiles/{profile_id}/backups/{category}` — upload raw encrypted bytes. Supply `X-Backup-Version` (positive integer).
- `GET /api/v1/profiles/{profile_id}/backups/{category}` — download the latest encrypted payload for a category.

The upload body is raw ciphertext, not JSON or multipart. The server calculates SHA-256 over ciphertext and does not decrypt or parse it. Backup versions are unique per profile/category.
