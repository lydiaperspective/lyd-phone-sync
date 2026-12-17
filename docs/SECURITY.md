# Security and deployment checklist

- Keep the API reachable only through Tailscale or a trusted private reverse proxy.
- Enable HTTPS. Tailscale Serve can provide HTTPS to tailnet clients; alternatively configure TLS at a reverse proxy.
- Replace example database and enrollment secrets before startup.
- Never commit `.env`, device tokens, private keys, or plaintext exports.
- Enrollment uses a shared bootstrap secret. Rotate it after initial device enrollment.
- Device bearer tokens are stored as SHA-256 hashes server-side and must be protected on the phone.
- Backup payloads are opaque ciphertext. Losing the client encryption key means losing access to the backup. Key recovery must be designed and tested before relying on this system.
- Restrict database and volume access. Back up PostgreSQL and encrypted-object storage together.
- This scaffold has not undergone a security audit and is not yet a finished production backup system.
