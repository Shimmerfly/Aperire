# Privacy Policy for Aperire

<!-- LAST_UPDATED: 2026-12-25 -->

**Aperire** is an open-source, local-first Android e-book reader with optional cloud sync and an optional sandboxed extension engine. We respect your privacy and design the app so that your books, reading habits, credentials, and notes remain under your control.

## 1. Data We Do Not Collect

Aperire does **not** operate any backend servers, analytics pipelines, crash telemetry collectors, or advertising SDKs. The developers of Aperire never collect, transmit, sell, or share your personal information, reading library, reading progress, or bookmarks.

## 2. Local Data Storage

All application data is stored locally on your device inside Aperire's private storage:

- Imported e-book files (`EPUB`, `MOBI`, `AZW3`, `AZW`, `FB2`, `TXT`), custom fonts, extracted book covers, and offline-cached chapters or EPUB3 archives saved from online source extensions.
- Reading progress, bookmarks, bookshelf categories, reading history, remote book bindings, and preferences (stored in a local Room database and DataStore).
- Optional cloud credentials and tokens (WebDAV passwords, S3 secret access keys, and Google / OneDrive OAuth tokens) as well as optional third-party source session cookies, all encrypted at rest using Android Keystore (`AES-GCM`).
- User-added third-party extension repository URLs, installed extension scripts (verified via SHA-256), and extension-scoped key-value state stored under Aperire's private app storage.

You can inspect, back up, or clear this data at any time from **Settings → Storage & cache**, or remove all local data by uninstalling the app.

## 3. Optional Online Sources, Cloud Sync & Third-Party Services

Online browsing, cloud sync, and other network features are optional and only communicate directly from your device to the services you choose. Aperire operates no developer backend or proxy servers for your reading activity:

### Optional User-Installed Extensions (Discover)

Aperire ships with **zero built-in online sources** and makes **no default extension network requests**. By default, the Discover tab remains hidden until you install an extension (configurable under **Settings → Book Management → Discover tab**). Only when you explicitly add a third-party HTTPS extension repository URL and install an extension in **Settings → Book Management → Extensions** does Aperire perform extension network activity:

- **Explicit Permission & Integrity Verification**: Before installing an extension—or applying an update that expands its declared domain scope—Aperire displays the extension's allowed `domains` whitelist for your confirmation and verifies every downloaded script against its declared SHA-256 digest.
- **Direct Domain-Restricted Requests**: Installed extensions execute inside a local QuickJS sandbox and can only send requests to the public domains declared in their manifest (enforced by `ExtensionHttpBridge`). Cover artwork and public illustrations hosted on external HTTPS CDNs are fetched using a separate cookieless HTTP client so session cookies never leak.
- **Optional Source Account Sign-In**: If you choose to sign in to a site supported by an installed extension, authentication happens directly with that website inside an in-app WebView. Resulting session cookies are encrypted at rest on your device using Android Keystore (`AES-GCM`) and are sent only to that extension's declared domains. You can sign out, delete cookies, or uninstall the extension at any time.
- **Third-Party Responsibility**: Aperire does not host, audit, or endorse third-party extension repositories or external websites. Any repository URL you add is contacted directly from your device.

### Google Drive

If you choose to sign in with Google and connect Google Drive:

- **Authentication & Profile Information**: Aperire uses standard OAuth 2.0 Authorization Code Flow with PKCE directly against Google's identity endpoints (`accounts.google.com`, `oauth2.googleapis.com`, and `openidconnect.googleapis.com`) without Google Play Services. It reads your basic Google account profile (display name, email address, and profile photo) solely to display your signed-in status inside the app.
- **Google Drive Access (Incremental Permissions)**:
  - **App-private storage (`https://www.googleapis.com/auth/drive.appdata`)**: Requested upon enabling Google Drive sync, used exclusively to store and synchronize your reading progress, bookmarks, bookshelf categories, reading history, and app settings inside Aperire's hidden AppData folder.
  - **App-managed book folder (`https://www.googleapis.com/auth/drive.file`)**: Requested incrementally only when you explicitly upload local e-books to Google Drive or browse/download books from Aperire's dedicated `Aperire` folder. This scope only grants access to files and folders created by Aperire and cannot view or modify any other files in your Google Drive.
- **Local Token Storage & Direct Communication (No Backend Servers)**: Aperire is a purely client-side Android application. Access and refresh tokens are encrypted at rest on your device using Android Keystore (`AES-GCM`). All Google API requests are made directly from your device to Google's APIs (`googleapis.com`) without any intermediate server controlled by the developers or any third party.
- **Limited Use Disclosure**: Aperire's use and transfer to any other app of information received from Google APIs will adhere to the [Google API Services User Data Policy](https://developers.google.com/terms/api-services-user-data-policy), including the Limited Use requirements. We do not use Google user data for advertising, profiling, or training AI/ML models, and we never share it with third parties.
- **Revoking Access**: You can sign out in **Settings → Cloud sync** (via the account card at the top of Settings) at any time, and revoke Aperire's permissions or delete its AppData folder from your [Google Account Permissions](https://myaccount.google.com/permissions).

### OneDrive

If you choose to sign in with Microsoft and connect OneDrive:

- **Authentication & Scopes**: Aperire uses OAuth 2.0 Authorization Code Flow with PKCE directly against Microsoft identity endpoints (`login.microsoftonline.com`) and Microsoft Graph (`graph.microsoft.com`), requesting `openid`, `profile`, `User.Read`, `offline_access`, `Files.ReadWrite.AppFolder`, and `Files.ReadWrite`.
- **Usage**: Your basic profile is used solely to display your signed-in status inside the app; OneDrive AppFolder storage is used for syncing reading progress, bookmarks, categories, reading history, and settings; and general OneDrive access is used only when you explicitly browse, download, or upload e-books in folders you choose.
- **Local Token Storage & Direct Communication**: Access and refresh tokens are encrypted at rest on your device using Android Keystore (`AES-GCM`) and are sent directly to Microsoft's APIs without any intermediate server controlled by Aperire.
- **Revoking Access**: You can sign out in **Settings → Cloud sync** (via the account card at the top of Settings) at any time, and revoke Aperire's permissions from your [Microsoft Account Privacy & App Permissions](https://account.live.com/consent/Manage).

### WebDAV

If you configure a WebDAV server (including a self-hosted NAS or Alist instance):

- Aperire connects directly to the server URL you specify using your configured credentials.
- Both `HTTPS` (recommended) and `HTTP` (intended for trusted local networks / NAS) are supported based on your explicit selection.
- No intermediate server controlled by Aperire ever receives your credentials or files.

### S3-Compatible Storage

If you configure an S3-compatible object storage service (such as AWS S3, Cloudflare R2, MinIO, or similar providers):

- Aperire connects directly to the endpoint and bucket you specify using AWS Signature Version 4.
- Your Secret Access Key is encrypted at rest on your device using Android Keystore (`AES-GCM`).
- No intermediate server controlled by Aperire ever receives your credentials or files.

### Online Cover & Metadata Lookup

Online cover search and book metadata lookup are completely optional and never run automatically in the background. When you explicitly search for a replacement cover or auto-fill book metadata, Aperire sends only the search query you enter (and an ISBN when you enrich a specific candidate) directly to the provider you choose:

- **Bangumi** (`api.bgm.tv`)
- **Google Books** (`www.googleapis.com/books/v1/volumes`)
- **Bing Images** (`www.bing.com`, cover search only)
- **National Diet Library NDL Search & OpenBD** (`ndlsearch.ndl.go.jp/api/opensearch` and `api.openbd.jp/v1/get`, metadata lookup only)

Selected cover images are downloaded directly to your device's local app storage.

### GitHub Update Check & Changelog

Aperire automatically checks for updates on startup when the app is settled on the main bookshelf (enabled by default and throttled by channel; you can disable this anytime under **Settings → About → Auto-check for updates**). It also requests updates when you manually tap **Check for updates** or open **Changelog** in **Settings → About**. In all cases, Aperire sends a standard HTTPS `GET` request to the public GitHub Releases API (`api.github.com/repos/sayakaho/Aperire/releases`) to check for newer versions or display release notes. No personal or device-identifying data is included.

## 4. Permissions

- **Storage / SAF (`ACTION_OPEN_DOCUMENT`, `ACTION_OPEN_DOCUMENT_TREE`, `ACTION_CREATE_DOCUMENT`, `ACTION_VIEW`, `ACTION_SEND`)**: Used only to read book files or custom fonts, select folders for library scanning or automatic `.aperire` local backups, write backup files to a folder you explicitly choose, or open book files you share into Aperire. Local SAF book imports default to in-place persisted URI references (`LOCAL_SAF`) rather than copying your original files.
- **Network (`INTERNET`, `ACCESS_NETWORK_STATE`)**: Used for third-party extension repository fetches, Discover browsing and offline caching (if you install extensions), cloud sync and background cloud auto-sync (when you enable it), local auto-backup scheduling to a chosen SAF folder, cloud folder transfers, online cover search & metadata lookup, and update/changelog checks on startup (when auto-check is enabled, which you can turn off) or when triggered manually.
- **Notifications & Foreground Services (`POST_NOTIFICATIONS`, `FOREGROUND_SERVICE`)**: Used only to display active Text-to-Speech (TTS) playback controls and book transfer/download progress.
- **App Updates (`REQUEST_INSTALL_PACKAGES`)**: Used only when you explicitly download a new Aperire release in **Settings → About** and tap to launch Android's package installer for that APK.

## 5. Children's Privacy

Aperire does not knowingly collect personal information from anyone, including children under 13.

## 6. Changes & Contact

Updates to this Privacy Policy will be published in this document in the [Aperire GitHub repository](https://github.com/sayakaho/Aperire) and at [aperire.dollchestra.com/privacy](https://aperire.dollchestra.com/privacy). For questions or privacy inquiries, please email [contact@dollchestra.com](mailto:contact@dollchestra.com) or open an issue on [GitHub Issues](https://github.com/sayakaho/Aperire/issues).
