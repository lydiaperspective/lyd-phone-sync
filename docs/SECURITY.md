# Security and deployment checklist

- The Compose stack binds the API to localhost only. Keep it reachable only through Tailscale or a trusted private reverse proxy.
- Enable HTTPS for remote access. Tailscale Serve can provide HTTPS to tailnet clients; alternatively configure TLS at a reverse proxy on the host.
- Generate distinct URL-safe secrets for `POSTGRES_PASSWORD` and `ENROLLMENT_TOKEN` (for example, `openssl rand -hex 32`) and keep them in the untracked `.env` file.
- Never commit `.env`, device tokens, private keys, or plaintext exports.
- Enrollment uses a shared bootstrap secret. Rotate it after initial device enrollment.
- Device bearer tokens are stored as SHA-256 hashes server-side and must be protected on the phone.
- Backup payloads are opaque ciphertext. Losing the client encryption key means losing access to the backup. Key recovery must be designed and tested before relying on this system.
- Restrict database and volume access. Back up PostgreSQL and encrypted-object storage together.
- The Compose file uses persistent named volumes for PostgreSQL and backup objects. `podman compose down` preserves them; `podman compose down -v` deletes them.
- This scaffold has not undergone a security audit and is not yet a finished production backup system.
