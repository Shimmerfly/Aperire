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

## 3. Build Automatically via GitHub Actions (Fork Friendly)

Fork this repository and add the following **Repository Secrets** in `Settings → Secrets and variables → Actions`:

| Secret | Required | Description |
| :--- | :--- | :--- |
| `PERSONAL_SIGNING_KEYSTORE_BASE64` | Yes | Base64 of `personal.jks` (`base64 -i keystore/personal.jks \| tr -d '\n'`) |
| `PERSONAL_SIGNING_STORE_PASSWORD` | Yes | Keystore password |
| `PERSONAL_SIGNING_KEY_ALIAS` | Yes | Key alias (e.g. `aperire-personal`) |
| `PERSONAL_SIGNING_KEY_PASSWORD` | Yes | Key password |
| `PERSONAL_GOOGLE_OAUTH_CLIENT_ID` | Yes | Android OAuth Client ID from step 2 (with custom URI scheme enabled) |
| `PERSONAL_RELEASE_TOKEN` | Optional | Fine-grained PAT (`Contents: Read and write`) if publishing to a separate/private repo |
| `PERSONAL_UPDATE_READ_TOKEN` | Optional | Fine-grained PAT (`Contents: Read-only`) if your update target repo is private |

Optional **Repository Variables**:

| Variable | Description |
| :--- | :--- |
| `PERSONAL_RELEASE_REPO` | Target `owner/repo` for releases (defaults to your forked repo when omitted; initialize with a README if using a new private repo) |
| `ENABLE_PERSONAL_RELEASE` | Set to `true` to automatically build a personal release alongside every release |

Run **Actions → Release → Run workflow** with `build_personal` enabled. The generated APK automatically points **Settings → About → Check for updates** to your target repository.

## 4. Or Build Locally

```bash
SIGNING_KEYSTORE_PATH=keystore/personal.jks \
SIGNING_STORE_PASSWORD="<password>" \
SIGNING_KEY_ALIAS="aperire-personal" \
SIGNING_KEY_PASSWORD="<password>" \
GOOGLE_DRIVE_READONLY_ENABLED=true \
GOOGLE_OAUTH_CLIENT_ID="<your-android-client-id>" \
./gradlew assembleRelease
```
