# Security and deployment checklist

- The Compose stack publishes API port 8080 on all host interfaces. Restrict it with the host firewall to trusted LAN clients; do not port-forward it publicly. Use HTTPS through Tailscale Serve or a trusted reverse proxy for remote access.
- Enable HTTPS for remote access. Tailscale Serve can provide HTTPS to tailnet clients; alternatively configure TLS at a reverse proxy on the host.
- Generate distinct URL-safe secrets for `POSTGRES_PASSWORD` and `ENROLLMENT_TOKEN` (for example, `openssl rand -hex 32`) and keep them in the untracked `.env` file.
- Never commit `.env`, device tokens, private keys, recovery codes, or plaintext exports.
- Enrollment uses a shared bootstrap secret. Rotate it after initial device enrollment.
- Device bearer tokens are stored as SHA-256 hashes server-side and must be protected on the phone.
- Backup payload encryption uses AES-256-GCM on the Android client. The server receives only opaque ciphertext; category and version are authenticated as additional data.
- The data-encryption key can be wrapped into an offline recovery bundle using PBKDF2-HMAC-SHA256 and AES-256-GCM. The recovery code and bundle must be saved separately. Neither should be uploaded to the server or committed to source control.
- Contacts backup now collects names and phone numbers locally, encrypts the JSON snapshot with AES-256-GCM, and uploads only ciphertext. The data key is stored encrypted in app-private preferences protected by Android Keystore.
- Before the first upload, the app asks the user to save a recovery code and wrapped-key bundle separately. Both are required for recovery on a fresh installation. The confirmation is user-attested; it does not verify the user actually saved the material.
- The current contacts sync is upload-only. Restore/import, fresh-install recovery UI, duplicate handling, and end-to-end recovery tests are still outstanding. Do not rely on this build as the only copy of important contacts.
- Losing both the device-held key and the recovery code/bundle means losing access to the backup. Test recovery on a second installation before relying on backups.
- Restrict database and volume access. Back up PostgreSQL and encrypted-object storage together.
- The Compose file uses persistent named volumes for PostgreSQL and backup objects. `podman compose down` preserves them; `podman compose down -v` deletes them.
- This scaffold has not undergone a security audit and is not yet a finished production backup system.
