@echo off
setlocal EnableExtensions DisableDelayedExpansion
set "PSModulePath=%SystemRoot%\System32\WindowsPowerShell\v1.0\Modules"
title BirdScope 1.1.0 - Local Android signer
pushd "%~dp0" || exit /b 1
set "APK=BirdScope-1.1.0-unsigned.apk"
set "OUTPUT=BirdScope-1.1.0.apk"
set "EXPECTED=5607c2141c00ebf7af03d1e01dbd7e73eeb99f76034bcdfad361ada8c99da3ba"
set "BS_TEMP=%TEMP%\BirdScope-%RANDOM%-%RANDOM%-%RANDOM%"
set "EXITCODE=1"
echo BirdScope 1.1.0 - Windows x64
echo Your keystore and passwords stay on this computer.
echo This helper downloads a temporary Eclipse Temurin 21 runtime and
echo Google Android SDK Build-Tools 36.0.0. No Android Studio is required.
echo Review Google's SDK license before continuing:
echo https://developer.android.com/studio/terms
echo.
if exist "%OUTPUT%" (
  echo Move the existing signed APK out of this folder before retrying.
  goto done
)
powershell.exe -NoProfile -Command "$ErrorActionPreference='Stop'; if ((Get-FileHash -LiteralPath $env:APK).Hash -ne ((Get-Content -LiteralPath 'SHA256SUMS' -First 1) -split '\s+')[0]) { throw 'APK checksum mismatch. Extract the complete kit again.' }"
if errorlevel 1 goto done
choice /C YN /N /M "Do you accept the Android SDK terms and want to download the tools? [Y/N] "
if errorlevel 2 goto done
if not errorlevel 1 goto done
mkdir "%BS_TEMP%" || goto done
echo Downloading and checking Java...
call :fetch "https://github.com/adoptium/temurin21-binaries/releases/download/jdk-21.0.13.1+2/OpenJDK21U-jre_x64_windows_hotspot_21.0.13.1_2.zip" "e15ee1e54a5a3b38027a09cedfa87bc3348d7dd3ce50866dd3d9671d7fffc6c1" java
if errorlevel 1 goto failed
echo Downloading and checking Android Build-Tools...
call :fetch "https://dl.google.com/android/repository/build-tools_r36_windows.zip" "AA1095CB14D83E483818A748A2C06FAAEB8E601561B06A356A119A1B2CA280D3" sdk
if errorlevel 1 goto failed
set "BS_JAVA="
set "BS_SIGNER="
for /r "%BS_TEMP%\java" %%F in (java.exe) do if exist "%%F" set "BS_JAVA=%%F"
for /r "%BS_TEMP%\sdk" %%F in (apksigner.jar) do if exist "%%F" set "BS_SIGNER=%%F"
if not defined BS_JAVA goto failed
if not defined BS_SIGNER goto failed
"%BS_JAVA%" -jar "%BS_SIGNER%" version || goto failed
echo Select your original signing.keystore. Enter passwords in this window only.
echo Nothing may appear as you type. Press Enter after each password.
powershell.exe -NoProfile -STA -Command "$ErrorActionPreference='Stop'; Add-Type -AssemblyName System.Windows.Forms; $d=New-Object System.Windows.Forms.OpenFileDialog; $d.Title='Select the original BirdScope keystore'; $d.Filter='Keystore files|*.keystore;*.jks;*.p12|All files|*.*'; if ($d.ShowDialog() -ne 'OK') {exit 1}; & $env:BS_JAVA -jar $env:BS_SIGNER sign --ks $d.FileName --v4-signing-enabled false --out (Join-Path $env:BS_TEMP 'signed.apk') $env:APK; exit $LASTEXITCODE"
if errorlevel 1 goto failed
"%BS_JAVA%" -jar "%BS_SIGNER%" verify --print-certs "%BS_TEMP%\signed.apk" > "%BS_TEMP%\cert.txt"
if errorlevel 1 goto failed
powershell.exe -NoProfile -Command "$ErrorActionPreference='Stop'; $certs=@(Get-Content -LiteralPath (Join-Path $env:BS_TEMP 'cert.txt') | Where-Object { $_ -match 'certificate SHA-256 digest:' }); if ($certs.Count -ne 1 -or ($certs[0] -split 'digest: ')[-1].Trim() -ne $env:EXPECTED) { throw 'Certificate mismatch. Select the original v1.0.0 keystore.' }; [IO.File]::Copy((Join-Path $env:BS_TEMP 'signed.apk'),(Join-Path (Get-Location).Path $env:OUTPUT),$false)"
if errorlevel 1 goto failed
echo SUCCESS - Original certificate verified. Your file is %OUTPUT%
set "EXITCODE=0"
goto cleanup
:failed
echo Signing stopped. Review the message above. Keep passwords private.
:cleanup
rmdir /s /q "%BS_TEMP%"
:done
popd
pause
exit /b %EXITCODE%

:fetch
curl.exe --fail --silent --show-error --location --retry 2 --proto "=https" --proto-redir "=https" "%~1" --output "%BS_TEMP%\%~3.zip"
if errorlevel 1 exit /b 1
powershell.exe -NoProfile -Command "$ErrorActionPreference='Stop'; $file=Join-Path $env:BS_TEMP '%~3.zip'; if ((Get-FileHash -LiteralPath $file).Hash -ne '%~2') { throw 'Tool checksum failed' }; Add-Type -AssemblyName System.IO.Compression.FileSystem; [IO.Compression.ZipFile]::ExtractToDirectory($file,(Join-Path $env:BS_TEMP '%~3'))"
exit /b %errorlevel%
