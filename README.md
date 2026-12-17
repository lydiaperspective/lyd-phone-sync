# Lyd Phone Sync

Self-hosted Android data synchronization for devices you control.

Initial scope: FastAPI, PostgreSQL, Podman Compose, device enrollment, named profiles, opaque encrypted backup storage, and an Android Kotlin starter app.

## Quick start

The Compose stack contains the API and PostgreSQL database, their private network, persistent database and backup volumes, startup ordering, health checks, and automatic Alembic migrations. On first start, the API creates the schema from the checked-in migration history. Existing installations created by the earlier scaffold are detected and baselined if all three application tables are present. You only need Podman Compose and a local `.env` file for secrets/configuration.

1. Copy `.env.example` to `.env`.
2. Generate two different URL-safe secrets with `openssl rand -hex 32`; set one as `POSTGRES_PASSWORD` and copy that same value into the password portion of `DATABASE_URL`. Use the other as `ENROLLMENT_TOKEN`.
3. Start the complete server stack from the repository root:

   ```sh
   podman compose -f deployment/compose.yaml up -d --build
   ```

4. Check service status and API health:

   ```sh
   podman compose -f deployment/compose.yaml ps
   curl http://127.0.0.1:8080/health
   ```

5. Keep the API private. It is published on localhost only; use Tailscale Serve or a trusted HTTPS reverse proxy on the host for remote access.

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

## Android development APK

GitHub Actions builds the Android **debug APK** when Android source changes are pushed to `main`, or when the workflow is started manually from the Actions tab.

The workflow publishes a separate prerelease for each run, named **Development build #N** with a unique `dev-N` tag. Download `lyd-phone-sync-debug.apk` from the repository's [Releases](https://github.com/lydiaperspective/lyd-phone-sync/releases) page. Each workflow run also keeps the APK as a downloadable Actions artifact for 14 days.

This is an unsigned-by-you debug build intended for development/testing, not an F-Droid-ready or production release. Android may require you to approve installation from the app/source you use to open the APK. The app is still an early starter and does not yet perform phone-data synchronization.
