# GPS Map Camera (Android)

Android app that captures photos or picks gallery images and stamps a GPS Map Camera watermark containing:
- Satellite map thumbnail with red location pin
- City, State, Country header
- Plus Code + full street address
- Latitude & Longitude (`6` decimal places)
- Date, time, and GMT offset

## GitHub Actions APK Build & Release

1. Push this project to a GitHub repository.
2. *(Optional for signed release APKs)* Add these 4 Repository Secrets under **Settings -> Secrets and variables -> Actions**:
   - `KEYSTORE_BASE64`: Base64-encoded `.jks` keystore (`base64 -w 0 release-key.jks`)
   - `KEYSTORE_PASSWORD`: Keystore password
   - `KEY_ALIAS`: Key alias
   - `KEY_PASSWORD`: Key password
   *(If omitted, the workflow builds a debug-signed release APK automatically so builds still succeed out of the box.)*
3. Trigger a build via **Actions -> Build & Release Android APK -> Run workflow**, or push a version tag:
   ```bash
   git tag v1.0.0
   git push origin v1.0.0
   ```
# GPS-Tracking
