# RideBook Driver — GitHub Actions APK Builder

Live Web App URL: `https://glacial-brown-gaur-91.hostingersite.com/`

## Permissions Included
- **Location**: `ACCESS_FINE_LOCATION` & `ACCESS_COARSE_LOCATION` + WebView Geolocation prompt handler
- **Camera**: `CAMERA` + FileProvider capture & gallery chooser for KYC/profile uploads
- **Notifications**: `POST_NOTIFICATIONS` (Android 13+) + high-priority notification channel
- **Microphone for In-App Calls**: `RECORD_AUDIO` & `MODIFY_AUDIO_SETTINGS` + WebView `PermissionRequest` handler for WebRTC audio calls + `mediaPlaybackRequiresUserGesture(false)`

## How to Build the APK on GitHub
1. Extract this zip file and upload all files (including the hidden `.github/workflows/build-apk.yml` folder) to a new GitHub repository (`main` or `master` branch).
2. Open the **Actions** tab on GitHub — the **Build RideBook Driver APK** workflow runs automatically (you can also click **Run workflow** manually).
3. When the build finishes (~2–4 minutes), download **RideBook-Driver-Debug-APK** from the **Artifacts** section and install `app-debug.apk` directly on your Android phone.
   - To publish on Google Play later, sign `app-release-unsigned.apk` with your keystore (or add keystore secrets to the workflow).
