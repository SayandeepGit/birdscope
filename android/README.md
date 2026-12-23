# Sign BirdScope 1.1.0 on a Windows x64 computer

1. Extract the entire GitHub Actions ZIP to a folder on your PC. Keep the original PWABuilder signing.keystore and signing-key-info.txt separate and private.
2. Double-click Sign-BirdScope.cmd. The script verifies the unsigned APK first. Review Google's Android SDK terms and choose Y only if you agree. It fetches the portable Temurin 21 runtime and Android SDK Build-Tools 36.0.0 using HTTPS, checks SHA-256 hashes and extracts them to a temporary folder. You need internet access, Windows PowerShell, curl.exe and roughly 600 MB of free space. No Android Studio installation is needed.
3. Choose the original signing.keystore. Use the password from signing-key-info.txt at the local keystore password prompt. If prompted for a separate key password, use that entry. Your passwords do not appear as you type. Do not share the files or passwords.
4. After SUCCESS, test BirdScope-1.1.0.apk over v1.0.0 on your phone without uninstalling. Only distribute the signed APK after testing. The script refuses a different certificate, and removes temporary files on normal exit.
5. If your computer already has Java and Android Build-Tools you can instead run ./Sign-BirdScope.ps1 from PowerShell. This alternative also accepts -Alias for a keystore with multiple entries.

The original com.birdscope.app executable code and permissions are preserved. Version code 2 updates the launcher, notification icon and black splash screen. The original certificate SHA-256 is 5607c2141c00ebf7af03d1e01dbd7e73eeb99f76034bcdfad361ada8c99da3ba.
