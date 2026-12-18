# BirdScope Android 1.1.0

This kit contains an **unsigned** Android update. Keep your password, signing key and original PWABuilder ZIP private. Only the final signed APK should be distributed.

## Sign locally on Windows

1. Extract this kit and find the original PWABuilder signing.keystore. Its password and key alias may be in signing-key-info.txt in the original download. Keep those files outside the repository.
2. Install Android SDK Build-Tools via Android Studio and have Java available. Open PowerShell in the extracted kit directory.
3. Run `./Sign-BirdScope.ps1` and enter the path to the original keystore. Enter passwords only at the local prompts. If there are multiple aliases, run `./Sign-BirdScope.ps1 -Alias 'YOUR_ALIAS'`. You can also supply a path with `-ApkSigner 'C:\path\to\apksigner.bat'`.
4. The script checks the unsigned file hash, signs a temporary copy and verifies the v1.0.0 signing certificate before producing **BirdScope-1.1.0.apk**. If the certificate differs, it removes only that temporary copy.
5. Test installation over v1.0.0 without uninstalling it. Check the icon, startup screen, favorites, location button and recent reports. Publish only after testing. If the keystore is missing, stop and locate a backup.

## Build details

The workflow pins the original GitHub release and Apktool by SHA-256. It updates Android resources and version metadata, checks APK alignment, and compares the executable DEX files, launch activity, SDK levels and permissions with the original. Future native feature development should use the original PWABuilder project.

- Package `com.birdscope.app`, version code 2
- Site https://sayandeepgit.github.io/birdscope/
- Original SHA-256 signing certificate `5607c2141c00ebf7af03d1e01dbd7e73eeb99f76034bcdfad361ada8c99da3ba`
- Existing approximate and precise location plus notification declarations are retained. This does not create a push notification subscription or background location service.
