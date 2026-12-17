# Lyd Phone Sync

Self-hosted Android data synchronization for devices you control.

Initial scope: FastAPI, PostgreSQL, Podman Compose, device enrollment, named profiles, opaque encrypted backup storage, and an Android Kotlin starter app.

## Quick start

1. Copy `.env.example` to `.env`.
2. Replace the database password and enrollment token with long random secrets.
3. Run `podman compose -f deployment/compose.yaml up -d --build`.
4. Reach the API through your Tailscale network. The API binds to localhost by default; use Tailscale Serve or a trusted HTTPS reverse proxy.

See docs/SECURITY.md before storing personal data.

The server stores encrypted payload bytes and never receives the client encryption key. Contacts and launcher-visible app inventory are the first Android collectors. SMS, call logs and Seedvault require separate feasibility work. Photos are intentionally excluded in favor of Immich.

This is an initial development scaffold, not a security-audited production backup system.