# BDroid X Studio for Android

**2.0.0-beta4 • 21 December 2026 • ARM64 • Android 8.0 or newer**

This is a modified Android edition based on BDroid X 1.5.3 by Ark Repoleved. It adapts the interface, artwork and costume data from BD2ModManager by bruhnn, version 4.5.2. This beta is an independent build.

Studio uses the separate application ID `com.example.bd2modmanager.studio` and a separate signing certificate. You can keep your existing BDroid X installation. Studio has its own settings, folder permission and saved profiles. Both managers can access the same files if you select the same folder.

## Test one install and restore after an access error

Extract the APK from the installer ZIP and choose **Update**. Beta 4 uses the same Studio package and signing certificate as Beta 3. Keep Studio installed to preserve settings and profiles. Use a fresh export after updating.

1. Close BrownDust II. In **Tools**, match the game’s texture quality and confirm that Shizuku is connected. **Test connection** checks read access to the top-level game folder.
2. Pick one mod in a group you are happy to return to its original state. To check the starting point, open the mod’s details and tap **Restore original → Prepare original → Check original**. This compares the actual game file without changing it. If it differs, the group may already contain a mod. Pick a different group for a clean test. If it matches, close the dialog.
3. Select that mod and tap **Review → Repack selected → Check game files**. Read the result. If the file can be edited and you want to apply the export, tap **Copy batch to game**. Wait for **Mods copied**. **Mods verified** means the target already matched the repacked file.
4. If you launched the game to check the result, close it again. Open the same mod at the same texture quality. Tap **Restore original → Prepare original → Check original**. **Original verified** means the cache file already matches that original. If it differs and you want to remove every mod in this target group, tap **Copy original to game**. Wait for **Original restored**.
5. If a check reports a missing file, confirm the quality and game version. Load the costume in the game, let any downloads finish, close the game and check again. If Android denies both creating and editing files, keep the export. Repeating the command used for staged copies may encounter the same restriction. Use **Copy error details** in the dialog or **Tools → Copy transfer details** to see the last transfer and last check, stored separately on your phone.

## What happens during a copy

The private transfer worker sends only the current export in bounded blocks to the authorized Shizuku service. Studio skips files that already match. The file check compares the size and SHA-256 of each target. For a differing file it also tries to open it for editing without creating, truncating or writing anything. This cannot guarantee Android will allow a later write.

Studio first tries to verify a temporary file beside the destination and replace it atomically. If Android refuses that temporary file or the replacement, Studio can update an existing, writable game file in place. It saves and verifies both the incoming data and the previous file in a unique subfolder of `Download/BDroidStudio/Recovery/` before changing the game file. This needs enough free space for both. It checks the result and attempts to restore the previous bytes if an update fails.

Keep Studio open until verification finishes. An in-place write can be interrupted by losing power or stopping the process. A successful update or verified rollback normally removes the temporary backup. If rollback cannot be verified, keep the game closed and save the recovery folder with its `__data` and `target.txt` files. Never copy the whole recovery directory into the game. A batch can partially complete. Lost replies never trigger automatic retries. Use the check for the same target to find out what is currently installed.

## Start here

1. Install the Studio APK on an ARM64 Android device. Open **Browse characters** for a first look at the 215 bundled costumes. This works before granting folder access.
2. Under **Mods**, tap **Choose mods folder**. Select the folder containing your mod ZIPs and unzipped mod subfolders. Use a dedicated directory such as `Documents/BD2Mods`. Pick the parent of the individual mods. The game data folder is a separate location.
3. Allow folder access. The first scan needs internet to retrieve game metadata for the Android resolver. For an existing folder you may need to grant access again after a storage change. To switch folders, use **Tools → Mods folder**.
4. Set **Tools → Texture quality** to match the game. Studio supports SD, HD and FHD, with optional ASTC compression. Choose **Import ZIP** or the **+** button to copy a new archive into your selected folder. Duplicate names are refused.
5. Check a mod to select it. Use the overflow menu for details, or long-press a row for the existing Spine preview. **Profiles → Save selection** saves the chosen set in the current folder's profile list. Load a profile to reselect available files. Moving or renaming files may change their Android document IDs.
6. Tap **Review** to inspect the full selection across filters. Shared target groups are flagged because two mods can replace the same asset. Remove unwanted entries before pressing **Repack selected**. The app exports a batch first. A check mark tracks your selection and does not confirm what the game has installed.

## Transfer and restore

Use only trusted mods you have permission to use. Keep backups of your mod sources and any files you want to restore. Close the game before copying. Start with one nonessential mod and inspect the export and any warnings first.

On Android 10 and later each repack or restore is staged in its own `Download/BDroidStudio/<batch>/Shared/` directory. Android 8 and 9 use the app-specific external Downloads directory. The result dialog shows the path. New batches leave previous exports in place. Remove old batches yourself when you no longer need them.

If you already use Shizuku, you can authorize it from **Tools → Shizuku** before repacking. **Copy batch to game** copies the current export into the game's UnityCache. This can overwrite game files. The app leaves the export available. You can also keep the export and use an authorized file-transfer method. The built-in copy workflow assumes the primary Android storage user and the global game package `com.neowizgames.game.browndust2`. Phone restrictions and secondary profiles may prevent access.

### Optional Windows transfer

Close the game and use a trusted computer. You only need this section if you choose **Manual transfer options**. Android must allow access to both folders. Install [Android SDK Platform-Tools](https://developer.android.com/tools/releases/platform-tools) on the PC, enable USB debugging under Developer options, connect the phone with a data cable and approve your own PC when prompted. In Windows PowerShell opened inside the extracted platform-tools folder, run the following first.

```powershell
.\adb.exe devices
```

Check that precisely the intended device appears with the status `device`. Then open the phone's shell.

```powershell
.\adb.exe shell
```

At the Android prompt, paste only the command from **Manual transfer options → Copy shell command** for the correct operation. Transfer the command text to your PC first. The command checks the contents of each temporary file before replacing its destination. If access is denied, stop and check the error. The command cannot grant access. Use `exit` to leave the shell and turn USB debugging back off when finished. See [Android's ADB guide](https://developer.android.com/tools/adb).

### Restoring and merging

Use **Restore original** in a mod's details to export the original target bundle. Applying it replaces every modification in that target group. **Merge Spine** modifies the selected unzipped folder in place after confirmation. Back it up before merging.

## Finding mods

- Search by name, costume, asset ID or author. Combine fields such as `character:diana type:cutscene`, `author:h.coel`, `costume:witch` or `mod:idle`. The author comes from filename tags. The Modified value comes from the Android file provider.
- **Select shown** acts on the visible results that have a known destination. **Needs review** helps locate archives with unresolved destinations. Look for lowercase game asset names and matching image references inside the atlas. Try **Tools → Refresh game catalog** with a working connection if files remain unresolved.
- The **Characters** tab groups matched mods by costume. Grid and list views include availability, mod type, release sorting, element, character and collaboration filters. A card's count reflects files in the folder. The gallery is a snapshot from the supplied PC project. It does not read account ownership or unlock content. A new costume may be absent from the gallery while its mods still appear in **Mods**.
- Phones use bottom navigation. Wide screens switch to a side rail or a full sidebar. Large tablets also show a table and persistent gallery filters.

## Screen previews

These renders use sample rows from the UI tests. The installed app starts with your own folder and no sample mods.

[First launch](docs/previews/first.png) · [Mods](docs/previews/mods.png) · [Characters](docs/previews/characters.png) · [Tools](docs/previews/tools.png) · [Landscape](docs/previews/landscape.png) · [Tablet](docs/previews/tablet.png) · [Wide mod table](docs/previews/wide-mods.png) · [Small phone](docs/previews/small.png)

## Build and test

Use a JDK 17 Gradle runtime, Android SDK Platform 34 and Build Tools 34.0.0. Install Python 3.8 on the build host for the inherited Chaquopy 15.0.1 configuration. Make it discoverable on PATH. Set ANDROID_HOME or configure the Android SDK in Android Studio. The first build needs network access to fetch Gradle and dependencies. The wrapper pins Gradle 8.14.2 by SHA-256.

Run from the project root on Windows with PowerShell.

```powershell
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest
```

On Linux or macOS run the following command.

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest
```

Find the debug package at `app/build/outputs/apk/debug/app-debug.apk`. For a separately signed release, supply your own KEYSTORE_PATH, KEYSTORE_PASSWORD, KEY_ALIAS and KEY_PASSWORD as environment variables and run the wrapper with `:app:assembleRelease`. Keep the key private. A differently signed package cannot update the distributed beta in place. Use a separate application ID for a side-by-side development build if you want to retain Studio's private data.

The host tests cover real read-only directory and file permissions, backup failures, incomplete writes, rollback and retained recovery files. The Robolectric tests run on Android API 34 with local fixtures. Transfer tests simulate a disconnected worker, same-file detection, read-only comparison, exact block copies, interrupted streams, and post-copy checks. A real Shizuku process and the phone's storage policies must be checked on the device. They cover launching without a folder, artwork and identifier lookup, search, filters, selection, review, profile entry and storage, ZIP import, duplicate refusal, selection retention, distinct output folders and adaptive layouts. They also render the UI into `app/build/studio-renders/`. A physical-device check is still required for the Android folder picker, native texture libraries, network downloads, live repacking, WebView animations, game launch and Shizuku transfer. Native binaries supplied by the Android project limit this build to ARM64. The bundled native libraries use 4 KB alignment. Devices requiring 16 KB memory pages may need Android compatibility support.

Detailed checks and the beta APK checksum are in [Build checks](docs/Build-checks.md).

## Changes and attribution

This edition replaces the primary Compose interface and navigation, adds the local wardrobe, folder-scoped selection profiles, ZIP import, persistent folder access, conflict review and isolated batch exports. It retains the Android project's Python resolver, repacker, preview and tools. Windows-specific loading, executable management and PC profile synchronization are outside this Android edition.

- BDroid X by Ark Repoleved. See [the original MIT notice](notices/BDroid-X-MIT.txt) and [archived upstream documentation](docs/upstream/README.md) for the original contributors and dependencies. Those instructions describe the earlier app.
- BD2ModManager by bruhnn. Created by @bruhnn. See [the PC project notice](notices/BD2ModManager-NOTICE.txt) and [GPL v3](LICENSE). The interface identifies Studio as a modified edition.
- The supplied game artwork, names, third-party libraries and binaries remain subject to their respective owners' rights and license terms. The software notices do not grant independent rights to the game artwork.
