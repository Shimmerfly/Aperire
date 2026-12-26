# Personal Build with Full Google Drive Read-Only Browsing

Public GitHub releases of Aperire intentionally use only Google Drive's non-sensitive scopes (`drive.appdata` + `drive.file`) so anyone can use Google Drive sync without hitting Google's 100-user unverified cap or annual CASA audits.

If you want to browse and bind pre-existing folders anywhere in your personal Google Drive (`drive.readonly`), you can build your own signed APK with zero code changes using your own Google Cloud project.

## 1. Create a Signing Keystore

Generate a personal `.jks` keystore (keep it out of Git; `*.jks` is gitignored):

```bash
keytool -genkeypair -v -storetype PKCS12 \
  -keystore keystore/personal.jks \
  -alias aperire-personal \
  -keyalg EC -keysize 256 -sigalg SHA256withECDSA \
  -validity 10000

keytool -list -v -keystore keystore/personal.jks -alias aperire-personal
```

Copy the certificate **SHA-1** fingerprint.

## 2. Configure Your Own Google Cloud Project

1. Create a Google Cloud project and enable **Google Drive API**.
2. In **Google Auth Platform → Audience**, choose **External** and keep it in **Testing** mode, adding your own Google account under **Test users** (no OAuth verification or CASA required).
3. In **Clients**, create an **Android** OAuth 2.0 Client ID:
   - Set package name to `com.dollchestra.aperire` and paste your keystore's **SHA-1** fingerprint.
   - Open **Advanced settings** on that Android client, enable **Enable custom URI scheme**, and save.
   - Copy the generated **Android Client ID** (Aperire uses OAuth 2.0 Authorization Code Flow + PKCE with reverse client-ID redirect scheme `com.googleusercontent.apps.<CLIENT_ID_PREFIX>:/oauth2redirect` and requires no Google Play Services).

## 3. Build Automatically via GitHub Actions

> **Fork repository guard (important)**: `.github/workflows/release.yml` gates every job (`resolve-metadata`, `build-personal-apk`, `publish-personal`, etc.) on `github.repository == 'sayakaho/Aperire'`, and `scripts/ci-release-tools.py resolve-personal` refuses `PERSONAL_RELEASE_REPO == 'sayakaho/Aperire'`. Therefore the stock workflow **cannot run out-of-the-box inside a plain fork**: fork users must either (a) edit `github.repository == 'sayakaho/Aperire'` checks in `release.yml` on their fork to match `github.repository` (or remove the owner restriction on the personal jobs), or (b) run the **local build** in Section 4. Also keep `PERSONAL_RELEASE_REPO` pointing to a repository **other than** `sayakaho/Aperire` (`resolve-personal` enforces this guard regardless of workflow `if:` edits).

Add the following **Repository Secrets** in `Settings → Secrets and variables → Actions` (on a fork with the `github.repository` gate adapted, or on a private mirror):

| Secret | Required | Description |
| :--- | :--- | :--- |
| `PERSONAL_SIGNING_KEYSTORE_BASE64` | Yes | Base64 of `personal.jks` (`base64 -i keystore/personal.jks \| tr -d '\n'`) |
| `PERSONAL_SIGNING_STORE_PASSWORD` | Yes | Keystore password |
| `PERSONAL_SIGNING_KEY_ALIAS` | Yes | Key alias (e.g. `aperire-personal`) |
| `PERSONAL_SIGNING_KEY_PASSWORD` | Yes | Key password |
| `PERSONAL_GOOGLE_OAUTH_CLIENT_ID` | Yes | Android OAuth Client ID from step 2 (with custom URI scheme enabled) |
| `PERSONAL_RELEASE_TOKEN` | Conditional | Fine-grained PAT (`Contents: Read and write`) — **required whenever `PERSONAL_RELEASE_REPO` differs from the workflow's repository** (`cross_repo == true`, hard-enforced by `release.yml`); optional only when publishing to the same repo via `GITHUB_TOKEN` |
| `PERSONAL_UPDATE_READ_TOKEN` | Optional | Fine-grained PAT (`Contents: Read-only`) embedded into the APK if your update target repo is private |

Optional **Repository Variables**:

| Variable | Description |
| :--- | :--- |
| `PERSONAL_RELEASE_REPO` | Target `owner/repo` for personal releases. In the stock workflow it must be set explicitly (never `sayakaho/Aperire`); initialize it with a README if using a new private repo |
| `ENABLE_PERSONAL_RELEASE` | Set to `true` to automatically build a personal release alongside every official release |

Run **Actions → Release → Run workflow** with `build_personal` enabled (after resolving the `github.repository` guard on a fork). The generated APK automatically points **Settings → About → Check for updates** to your `PERSONAL_RELEASE_REPO`.

## 4. Or Build Locally

```bash
SIGNING_KEYSTORE_PATH=keystore/personal.jks \
SIGNING_STORE_PASSWORD="<password>" \
SIGNING_KEY_ALIAS="aperire-personal" \
SIGNING_KEY_PASSWORD="<password>" \
GOOGLE_DRIVE_READONLY_ENABLED=true \
GOOGLE_OAUTH_CLIENT_ID="<your-android-client-id>" \
UPDATE_GITHUB_REPO="<owner>/<personal-repo>" \
./gradlew assembleRelease
```

- `UPDATE_GITHUB_REPO` (env var or `-PUPDATE_GITHUB_REPO=owner/repo`) points in-app **Settings → About → Check for updates** to your personal release repository instead of upstream.
- Environment variables above can also be passed as Gradle project properties (`-PGOOGLE_DRIVE_READONLY_ENABLED=true -PGOOGLE_OAUTH_CLIENT_ID=<id> -PUPDATE_GITHUB_REPO=owner/repo`); for private update repos pass `UPDATE_GITHUB_TOKEN` / `-PUPDATE_GITHUB_TOKEN=...`.
