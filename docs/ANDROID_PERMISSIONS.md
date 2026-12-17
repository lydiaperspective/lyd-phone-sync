# Android permissions and F-Droid

The app requests Contacts access only when the user taps **Allow** in the in-app permissions panel. Android displays the runtime permission prompt; declining does not block account setup or server connection. Contacts access is intended for a future user-initiated encrypted contacts export and is not used by the current scaffold.

The app also offers an optional **Unrestricted battery use** action. This opens Android's system confirmation/settings flow for battery-optimization exemption. It is never launched automatically. Users can decline; Android may then delay background work. Exemption can increase battery consumption and should only be enabled if the user wants more reliable future background sync. Distribution policies may restrict apps requesting this exemption; re-check platform policy before publishing outside F-Droid.

- Installed apps: begin with launcher-visible packages through package queries. Do not request QUERY_ALL_PACKAGES initially; package visibility is intentionally limited.
- SMS and call history: no permissions are declared. Access is role- and policy-sensitive; do not add these permissions until a compliant design is agreed.
- Photos: intentionally excluded; use Immich.
- Seedvault: platform/ROM integration is required; ordinary app access is not assumed.

For F-Droid, keep the app free/open source, avoid proprietary SDK dependencies, and document reproducible builds as the project matures.
