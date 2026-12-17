# API reference

Base path: `/api/v1`. Health and account registration/login are public. Device-scoped endpoints require `Authorization: Bearer <device-token>`; account enrollment requires an account token.

- `GET /health` — health check.
- `POST /api/v1/account/register` — create an account with `email` and a password of at least 12 characters. Returns an account token.
- `POST /api/v1/account/login` — authenticate an account and issue a new account token (previous account session is invalidated).
- `POST /api/v1/account/logout` — revoke the current account token.
- `POST /api/v1/devices/enroll-account` — with the account bearer token, enroll this phone and receive a device token.
- `POST /api/v1/devices/enroll` — legacy bootstrap-token enrollment.
- `GET /api/v1/profiles` — list profiles belonging to the authenticated device.
- `GET /api/v1/account/profiles` — list profiles belonging to all devices enrolled to the authenticated account.
- `GET /api/v1/account/profiles/{profile_id}/backups` — list backup metadata for an account-owned profile.
- `GET /api/v1/account/profiles/{profile_id}/backups/{category}/{version}` — download one exact encrypted backup version for an account-owned profile.
- `POST /api/v1/profiles` — create a profile with `{ "name": "Pixel 10" }`.
- `DELETE /api/v1/profiles/{profile_id}` — delete a profile owned by the authenticated device and permanently remove its stored backup objects.
- `GET /api/v1/profiles/{profile_id}/backups` — list backup metadata.
- `PUT /api/v1/profiles/{profile_id}/backups/{category}` — upload raw encrypted bytes. Supply `X-Backup-Version` (positive integer).
- `GET /api/v1/profiles/{profile_id}/backups/{category}` — download the latest encrypted payload for a category.

The upload body is raw ciphertext, not JSON or multipart. The server calculates SHA-256 over ciphertext and does not decrypt or parse it. Backup versions are unique per profile/category. The server retains the newest `BACKUP_VERSIONS_TO_KEEP` versions for each profile/category (default `5`) and deletes older versions after a successful upload.

## Device revocation

A device can invalidate its own bearer token with `DELETE /api/v1/devices/me`. It returns `204 No Content`; the device must enroll again for a new token.

## LAN testing

The Android client accepts an HTTP LAN URL such as `http://192.168.1.20:8080` for development on a trusted private network. HTTP sends account credentials and tokens without transport encryption; use HTTPS for anything beyond isolated LAN testing.
