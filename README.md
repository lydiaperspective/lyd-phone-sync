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

See docs/SECURITY.md before storing personal data.

The server stores encrypted payload bytes and never receives the client encryption key. Contacts and launcher-visible app inventory are the first Android collectors. SMS, call logs and Seedvault require separate feasibility work. Photos are intentionally excluded in favor of Immich.

This is an initial development scaffold, not a security-audited production backup system.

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

`https://github.com/lydiaperspective/lyd-phone-sync`

Enable prereleases and configure the release asset filter to match exactly `^lyd-phone-sync-dev\\.apk# Lyd Phone Sync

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

See docs/SECURITY.md before storing personal data.

The server stores encrypted payload bytes and never receives the client encryption key. Contacts and launcher-visible app inventory are the first Android collectors. SMS, call logs and Seedvault require separate feasibility work. Photos are intentionally excluded in favor of Immich.

This is an initial development scaffold, not a security-audited production backup system.

 if Obtainium asks for an asset match/filter. Obtainium should then track the rolling `dev` prerelease and detect each increasing APK version code.

**Important when switching from debug builds:** an APK installed from the normal Android debug build is signed with Android's debug certificate, not the `lyd-slice-dev` key. Android will reject an in-place update across those signing certificates. Do not uninstall an existing test installation until its local app data and encryption/recovery keys are safely backed up; first test the signed Obtainium build on a spare device or after you have a verified migration plan.

The signed development channel is separate from an F-Droid production release. F-Droid publication and its reproducible-build requirements remain a separate task.
