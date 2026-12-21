# Coder (mint/black rebrand)

GitHub Actions build for the rebranded APK.

## What the build does

1. Downloads the base APK from Google Drive.
2. Decodes it with apktool.
3. Runs `scripts/patch_app.py`:
   - package name -> `com.shadowplay.app`
   - app name -> `Coder`
   - mint green accent (`#3EE6B0`) + dark surfaces
4. Downloads the mascot image and runs `scripts/make_icons.py` to make the mint 3D launcher icons.
5. Rebuilds, zipaligns, signs and uploads `Coder-mint.apk` as a workflow artifact.

## How to build

Actions -> Build Coder APK -> Run workflow. Download `Coder-mint-apk` from the run page.

Uninstall any old version first. The APK uses a debug signing key.
