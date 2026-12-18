# Lyd Phone Sync

Self-hosted Android data synchronization for devices you control.

Initial scope: FastAPI, PostgreSQL, Podman Compose, account registration/login, device enrollment, named profiles, opaque encrypted backup storage, and an Android Kotlin client.

## Quick start

The Compose stack contains the API and PostgreSQL database, their private network, persistent database and backup volumes, startup ordering, health checks, and automatic Alembic migrations. On first start, the API creates the schema from the checked-in migration history. Existing installations created by the earlier scaffold are detected and baselined if all three application tables are present. You only need Podman Compose and a local `.env` file for secrets/configuration.

1. Copy `.env.example` to `.env`.
2. Generate two different URL-safe secrets with `openssl rand -hex 32`; set one as `POSTGRES_PASSWORD` and copy that same value into the password portion of `DATABASE_URL`. Use the other as `ENROLLMENT_TOKEN`.
3. The API is published as `8080:8080` on all host network interfaces, so devices on your LAN can connect using the server's LAN IP. This is not limited to Tailscale or localhost.
4. Start the complete server stack from the repository root:

   ```sh
   podman compose -f deployment/compose.yaml up -d --build
   ```

5. Check service status and API health:

   ```sh
   podman compose -f deployment/compose.yaml ps
   curl http://127.0.0.1:8080/health
   ```

6. On the phone, enter `http://<server-LAN-IP>:8080`, tap **Test connection**, then register or log in. Both devices must be on the same trusted LAN and the host firewall must allow TCP port 8080 from that LAN.

**LAN security:** HTTP is unencrypted. It exposes account credentials and bearer tokens to anyone able to observe that network traffic. Use this only on a trusted isolated LAN for development; use HTTPS through a trusted reverse proxy or Tailscale Serve for remote/untrusted networks. Restrict host firewall access to your LAN; do not forward port 8080 from the public internet.

Useful operations:

```sh
podman compose -f deployment/compose.yaml logs -f
podman compose -f deployment/compose.yaml restart
podman compose -f deployment/compose.yaml down
```

`down` preserves the named data volumes. Do not use `down -v` unless you intend to permanently delete the database and stored backups. The Compose file builds the API image locally; PostgreSQL is pulled from the official image.

Set `BACKUP_VERSIONS_TO_KEEP` in `.env` to control how many newest versions are kept for each profile and category (default `5`; minimum `1`). The API prunes older versions after each successful upload. See docs/SECURITY.md before storing personal data.

## Web dashboard

Open `https://<your-server>/dashboard` (or `http://<server-LAN-IP>:8080/dashboard` for isolated LAN testing) and sign in with the same registered account email and password used in the Android app. The dashboard lists profiles across the account's enrolled devices, backup categories, versions, timestamps, checksums, and storage usage. It can download encrypted backup files. For Contacts backups, the browser can decrypt and display contacts locally after you provide the recovery bundle and recovery code. The bundle and code are processed only in the browser and are never sent to the server. Use HTTPS and a trusted device/browser before entering recovery material; clear decrypted data and log out when finished.

The Android **Settings** button opens a separate scrollable settings screen containing data-category toggles, sync scheduling, network/charging constraints, permissions, recovery-kit controls, and log out. The profile dropdown lets you select an existing profile, type a new name and create a profile, or delete a profile after confirmation. Deleting a profile permanently deletes its server-side backup versions.

The server stores encrypted payload bytes and never receives the client encryption key. Contacts, launcher-visible app inventory and Android calendar event snapshots are supported collectors. Enable categories individually in Android **Settings** and grant only the corresponding runtime permissions. Calendar snapshots include calendar names and event titles, descriptions, locations, times, time zones and recurrence definitions; Lyd reads calendar data but does not modify events on the phone. Calendar backups are encrypted on-device under the `calendar` category. The dashboard currently lists calendar backup metadata and encrypted downloads; browser-side calendar viewing/restore is not yet implemented. The CalDAV interoperability mode is a separate opt-in service planned as the next stage: standard CalDAV clients require server-readable calendar objects, so it will be kept separate from the end-to-end encrypted Lyd backup store and clearly labeled as not end-to-end encrypted. SMS, call logs and Seedvault require separate feasibility work. Photos are intentionally excluded in favor of Immich.

This is an initial development scaffold, not a security-audited production backup system.

## CalDAV interoperability (optional)

Lyd can run a separate Radicale CalDAV service for compatible calendar apps. This is intentionally independent of the encrypted Android `calendar` backup: CalDAV servers must read calendar objects, so this separate store is **not end-to-end encrypted**. The service is disabled by default and binds only to host loopback on port 5232. Create a dedicated bcrypt-hashed CalDAV credential file before enabling it, then expose it only through a trusted HTTPS reverse proxy or Tailscale Serve. Never reuse the Lyd account password. See [docs/CALDAV.md](docs/CALDAV.md) for setup, credentials, access controls and limitations. There is currently no automatic bridge between CalDAV collections and encrypted Lyd snapshots.


## Android development builds and Obtainium

GitHub Actions runs Android unit tests and builds a debug APK for pull requests and Android source changes. On pushes to `main` (and manual workflow runs from `main`), it also builds a **signed release APK** using the dedicated development signing key and publishes it to one rolling GitHub prerelease:

- Release tag: `dev` (updated to each successful main build)
- Release asset: `lyd-phone-sync-dev.apk`
- Application ID: `com.lydphonesync`
- Version name: `0.2.0-dev.<run>.<attempt>`; version code increases on every workflow run.

The release is signed with the `lyd-slice-dev` alias. Configure these repository Actions secrets under **Settings → Secrets and variables → Actions**:

- `ANDROID_SIGNING_KEYSTORE_BASE64`: base64-encoded JKS/keystore file
- `ANDROID_SIGNING_STORE_PASSWORD`: keystore password
- `ANDROID_SIGNING_KEY_PASSWORD`: password for the `lyd-slice-dev` key

The keystore must contain the `lyd-slice-dev` alias. Keep the keystore and passwords private; never commit them to the repository. If the signing key is lost or replaced, Android/Obtainium will not accept future APKs as updates to installations signed with the old key.

### Obtainium

Add the GitHub repository as the app source in Obtainium:

https://github.com/lydiaperspective/lyd-phone-sync

Enable prereleases and, if Obtainium asks for an asset-name filter, match `lyd-phone-sync-dev.apk`. Obtainium should then track the rolling `dev` prerelease and detect each increasing APK version code.

**Important when switching from debug builds:** an APK installed from the normal Android debug build is signed with Android's debug certificate, not the `lyd-slice-dev` key. Android will reject an in-place update across those signing certificates. Do not uninstall an existing test installation until its local app data and encryption/recovery keys are safely backed up; first test the signed Obtainium build on a spare device or after you have a verified migration plan.

The signed development channel is separate from an F-Droid production release. F-Droid publication and its reproducible-build requirements remain a separate task.
