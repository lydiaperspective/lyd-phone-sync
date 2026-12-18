# CalDAV interoperability service

Lyd's encrypted Android calendar snapshots and CalDAV interoperability are deliberately separate.

- The Android `calendar` backup is encrypted on the phone before it reaches the Lyd API. The API stores opaque ciphertext.
- Radicale provides a standards-compatible CalDAV endpoint for calendar applications. It must read calendar objects to serve them, so this separate collection store is **not end-to-end encrypted**.
- No automatic copy or conversion exists between the two stores. Do not assume a CalDAV calendar is included in encrypted Lyd backups.

## Enable the optional service

The service is disabled unless the Compose `caldav` profile is selected. It binds only to host loopback (default port 5232), not to the LAN interface. Do not change that binding to a public interface.

1. From the repository root, create a bcrypt password file. Replace `calendar-user` with a short username (letters, digits, hyphens and underscores are easiest for client compatibility):

   ```sh
   mkdir -p deployment/radicale
   podman run --rm --entrypoint htpasswd \
     -v "$PWD/deployment/radicale:/config:Z" \
     ghcr.io/kozea/radicale:3.9.3 \
     -B -c /config/users calendar-user
   ```

   The command prompts for the password. Use a unique password, not the Lyd account password. Keep `deployment/radicale/users` private and out of source control. To add another account, repeat the command without `-c` so the existing file is not replaced:

   ```sh
   podman run --rm --entrypoint htpasswd \
     -v "$PWD/deployment/radicale:/config:Z" \
     ghcr.io/kozea/radicale:3.9.3 \
     -B /config/users another-calendar-user
   ```

2. Start the optional service:

   ```sh
   podman compose --profile caldav -f deployment/compose.yaml up -d
   podman compose --profile caldav -f deployment/compose.yaml ps
   ```

3. Put it behind a trusted HTTPS reverse proxy or Tailscale Serve before connecting phones or computers. The backend listens on `127.0.0.1:5232`; configure the proxy to forward a dedicated hostname to that address without rewriting CalDAV request paths. Use HTTPS because CalDAV Basic authentication is not safe over plain HTTP.

4. In a CalDAV-compatible calendar app, add an account using the HTTPS hostname, the separate CalDAV username/password, and the app's automatic account discovery. If it requires a URL, use the service root URL (the proxy should preserve the full path).

## Access and storage

Radicale uses its `owner_only` authorization backend: an authenticated account can read and write only its own collections. The storage is in the separate `radicale_data` named volume, not `backup_data` or PostgreSQL. Deleting a Lyd profile does not delete CalDAV collections, and deleting a CalDAV account does not delete Lyd backups.

Manage credentials by editing the htpasswd file with the Radicale image's `htpasswd` utility, then restart the service if needed. Back up `radicale_data` separately and protect it as plaintext personal data. Do not commit the users file or a copy of the volume to Git.

## Current limitations

This is an independently managed CalDAV service foundation. It does not yet:
- use Lyd account login or automatically provision/revoke CalDAV credentials;
- expose calendar settings or CalDAV credentials in the Android app/dashboard;
- import/export between CalDAV and the encrypted `calendar` backup format;
- provide an encrypted CalDAV transport or encrypted server-side CalDAV storage;
- synchronize CalDAV changes into the Android encrypted snapshot automatically.

Those require explicit account lifecycle, migration, conflict and recovery designs. Until then, treat the two calendar modes as independent.
