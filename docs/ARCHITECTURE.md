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

Contacts and launcher-visible app inventory are the first planned collectors. SMS and call logs are not enabled pending Android role/permission and F-Droid policy review. Seedvault requires platform/ROM integration; ordinary app access is not assumed. Photos are out of scope because Immich handles them.
