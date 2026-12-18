# Architecture

The Android app is the data collector and encryption endpoint. The API authenticates devices, authorizes profile ownership, stores opaque ciphertext, and tracks metadata. PostgreSQL stores identity/profile/backup metadata; a persistent volume stores encrypted objects.

## Data flow
1. User configures the server URL and enrollment token.
2. App enrolls and receives a one-time device token.
3. App stores the token using Android Keystore-backed storage (client implementation pending).
4. App creates or selects a profile.
5. A collector reads data only after explicit user consent.
6. Client serializes and encrypts the export.
7. Server stores ciphertext without decrypting it.

Objects are stored under `<backup-root>/<profile-id>/<category>/<version>-<uuid>.blob`.

Contacts, launcher-visible app inventory and Android calendar event definitions are supported collectors. Calendar access is optional and requires the Android `READ_CALENDAR` runtime permission. Calendar snapshots preserve recurrence rules and are encrypted client-side under the `calendar` category before upload. The collector is read-only and does not write to the Android Calendar Provider.

CalDAV interoperability is a separate opt-in mode, not a transport for the encrypted Lyd snapshot. Standard CalDAV clients need server-readable iCalendar resources, so the interoperability service must use separate storage and credentials, be clearly marked as not end-to-end encrypted, and never silently mirror plaintext calendar data into the encrypted backup store. The first encrypted-calendar milestone does not yet provide CalDAV endpoints, calendar restore, conflict resolution, or browser-side calendar decryption.


## CalDAV interoperability service

The optional Radicale service is a separate process, collection volume and credential store. It is disabled unless the Compose `caldav` profile is selected and binds to host loopback only. It uses htpasswd authentication with bcrypt-hashed credentials and Radicale's `owner_only` rights backend. Its calendar objects are server-readable and therefore are not end-to-end encrypted. It never reads or writes the API's `backup_data` volume and there is no automatic bridge to encrypted Android calendar snapshots. See [CALDAV.md](CALDAV.md) for deployment details.

SMS and call logs are not enabled pending Android role/permission and F-Droid policy review. Seedvault requires platform/ROM integration; ordinary app access is not assumed. Photos are out of scope because Immich handles them.
