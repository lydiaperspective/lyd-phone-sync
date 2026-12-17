# Android permissions and F-Droid

The starter manifest should request Internet and Contacts access only.

- Contacts: request READ_CONTACTS at runtime immediately before an explicitly initiated export. Explain what is collected and where it is sent.
- Installed apps: begin with launcher-visible packages through package queries. Do not request QUERY_ALL_PACKAGES initially; package visibility is intentionally limited.
- SMS and call history: no permissions are declared in the starter. Access is role- and policy-sensitive; do not add these permissions until a compliant design is agreed.
- Photos: intentionally excluded; use Immich.
- Seedvault: platform/ROM integration is required; ordinary app access is not assumed.

For F-Droid, keep the app free/open source, avoid proprietary SDK dependencies, and document reproducible builds as the project matures.
