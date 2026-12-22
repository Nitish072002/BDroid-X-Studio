# Brown Lust II for Android

**2.0.0-beta10 · 22 December 2026 · ARM64 · Android 8.0 or newer**

Brown Lust II is an independent Android mod manager for BrownDust II. It builds on BDroid X 1.5.3 by Ark Repoleved and adapts artwork and costume data from BD2ModManager 4.5.2 by bruhnn.

## Update your existing app

Use the same installer variant you used for Beta 9. Check the previous ZIP filename if the icon already says Brown Lust II. Both packages contain the same features and display **Brown Lust II** after the update.

| Previous installation | Installer | Application ID |
| --- | --- | --- |
| BDroid X Cuts or Beta 9 Cuts | Cuts Update | `com.example.bd2modmanager.studio.cuts` |
| BDroid X Studio or Beta 9 Studio | Studio Update | `com.example.bd2modmanager.studio` |

1. Keep the existing app installed. Let any transfer finish and close the mod manager.
2. Extract the matching ZIP on the phone. Tap its APK and choose **Update**.
3. If Android offers a new installation when you expected an update, cancel and check the package. If your copy was signed locally with another key, build the matching variant with that same key. Uninstalling can erase saved app data.
4. Open Brown Lust II. Check your folder, saved profiles and texture quality. A matching update keeps the same app data and previously saved animation choices. Different application IDs have separate settings and storage permissions.

## Find installed mods after an update or reinstall

1. Return to Brown Lust II with Shizuku connected. After a clean install, choose the same mods folder again, approve Shizuku for this installation, and match **Tools → Texture quality** to BrownDust II. The app needs the current Android catalog for this quality.
2. Wait for the automatic file check to finish. A large collection can take time on the first pass. Keep the mod manager open. It examines one game target at a time and shows progress. You can continue browsing.
3. Open **Characters** to see verified green ticks or use **Mods → Filters → Status → Installed**. The character count is by costume. The Mods list counts individual matches.
4. To repeat the check, open **Tools → Check installed mods**. This action reads game files without copying mods into the game. You do not need to repack. If the game has updated, use **Tools → Refresh game catalog** first.

When no previous transfer record is available, the app checks the current UnityFS game file against the assets in the folder. It verifies texture data, atlas text and skeletons, including supported cutscene substitutions. It discards temporary copies after each check. Existing verified matches can use a saved size and SHA-256 digest on later checks.

Missing, unsupported, inaccessible or ambiguous targets stay unticked. Two identical variants in the same target cannot always be told apart after a reinstall. A partial or mixed replacement can also prevent a full match. The scan limits a new target snapshot to 256 MiB and requires enough private space for that snapshot and its staged candidate assets. It can recognize an installed cutscene without recreating deleted profile or preview settings.

## Find newly added mods

A blue **NEW** badge appears in front of each new mod. The first successful scan of a previously unseen folder establishes a baseline. An update can also use a matching Beta 9 file list. Import a ZIP with **+** or add a ZIP or mod folder through a file manager. Return to the app to check for changes. If your file provider does not report the change, use the circular refresh button on **Mods**.

Tap **New** above the list to see just the additions. The badge persists across launches until you open the details or preview for that source. Selecting all mods leaves the badges in place. Multiple Android targets from a single PC package share its badge. The count on the New filter is the number of new source files and folders.

[New mods and verified installs](docs/previews/new-mods.png)

## Choose an in-game cutscene

1. Open a mod’s details and tap **Preview animation**, or long-press the mod. Open the side panel with the arrow and scroll to **Animations**.
2. Tap a version such as `A_cut_v2` or `A_cut_v3` to watch it. Tap **Use A_cut_v2 in game** or the matching button for your selection. Check the **Next repack** line. The choice is saved locally for this mod.
3. Return to Mods. To change only the first cutscene, leave `B_cut` and the other tracks alone. Use **Review** to check the selection. If the target is shared, include any other compatible changes you want to retain and avoid competing skeletons.
4. Close BrownDust II. With Shizuku connected, tap **Repack selected → Copy batch to game**. Wait for verification before starting the game. Previously exported batches keep their old choices.

To undo one choice, preview the base name such as `A_cut` and tap **Use A_cut in game**. To clear all overrides for a mod, tap **Reset animation choices** in details. Repack and copy again to apply either change. **Restore original** removes the mods on that game target.

Supported variants use a matching base name and a version suffix, such as `_v2`, `_v3` or `V2`. The app copies the selected timeline into the base slot during export, leaving the original mod source and sibling animations intact. It only offers this control on supported Spine previews with a matching pair. If the skeleton changed or a second mod replaces it, resolve the conflict or reset and preview the current file. The app uses the mod’s existing timings. It cannot change the game’s external camera or scene scripting.

## Character installation status

The green ticks beside **Standing** and **Cutscene** mean that Brown Lust II verified the corresponding game file. A pink circle with a check means the mod is selected for review. The pink layers icon and the outlined character card indicate that one or more mods are selected. A dash means Brown Lust II has no verified install for that type. The **With mods** filter and the small mod count refer to the contents of your library. The installed count in the header counts costumes with a verified mod.

Brown Lust II checks file size and SHA-256 after copying. It saves the verified export identity locally and checks the game version and file again through Shizuku when you reopen Brown Lust II or rescan. Give large collections time to finish checking. FHD and HD share one catalog. SD is checked separately. Restoring a shared file clears its ticks. Switching profiles alone only changes the selection.

[Sample of verified Standing with Cutscene selected](docs/previews/verified-standing.png)

## Use a PC skin on Android

1. Keep the original ZIP or the unzipped mod folder together. Include the named `.modfile`, skeleton, atlas and PNG pages, including any `Textures` folder. Use **Mods → +** for a new ZIP. For an existing folder, tap the circular arrow in **Mods** to rescan.
2. Search for the skin. PC packages that point to separate Android bundles can appear as separate entries. For example, `char001206` identifies Liatris’s Neon Stalker standing skin and `cutscene_char001206` identifies the cutscene. Open the details to check the target. Select only the entries you want. If variants share a target, select one variant.
3. Close BrownDust II, connect Shizuku and check the quality in Tools. Use **Review → Repack selected** and inspect the results. **Copy batch to game** installs the successful exports. Wait for verification. To remove one, use **Review → Restore selected → Restore originals**.
4. If the PC package needs a texture page, keep it in the package with its original name. An incomplete skin or an asset missing from the Android catalog can remain unavailable. A preview alone cannot establish game compatibility.

The importer reads PC marker names and stages a separate copy of the selected assets. It maps atlas pages to the Android texture names and uses the existing Spine conversion and atlas merger. It accepts supported Spine 4.1 and 4.2 binary or JSON assets. It cannot run Windows code, desktop loader plugins or PC-only game bundles. A corresponding Android asset must exist. Your original mod folder and ZIP remain unchanged during import and repacking.

## If Beta 5 failed to prepare every original

A restore that reported zero restored and every file failed to prepare stopped before writing to the game. Leave app data and profiles in place. To try the update, close the game, connect Shizuku and keep the same texture quality. Clear the selection with **×**, check one previously failing mod you want to disable and tap **Review → Restore selected → Restore originals**. Once you see **Originals verified**, you can restore the remaining selection. Use Wi-Fi if possible.

Beta 6 resolves Android’s private cache path before checking each target and version. When the catalog and file sizes disagree, Brown Lust II checks a UnityFS bundle’s own length and block information. It rejects incomplete files and unexpected versions. After three consecutive failures to prepare originals, Brown Lust II stops further downloads for that batch. If that happens, use **Copy restore details** in the summary to review the reason before retrying. This copies text to your clipboard and sends nothing.

## Disable one mod or a whole selection

1. Close BrownDust II. Keep Shizuku running with Brown Lust II authorized and use the same texture quality you selected when installing.
2. In **Mods**, check the mods you want to disable. For all recognized mods, clear the search and filters first and tap **Select shown**. If everything is already checked, go straight to **Review**.
3. Tap **Review → Restore selected** from Mods or Characters. The button stays above **Repack selected** even with a long list. The review includes previously selected mods across filters.
4. Review the number of affected files. Restoring a shared file disables every mod applied to that file, including unselected mods. Brown Lust II warns when it knows of other mods in the library sharing that file. Tap **Cancel** to leave everything as it is, or **Restore originals** to proceed.
5. Keep Brown Lust II open. The app checks the game cache and reuses or downloads originals one file at a time. It skips missing files and avoids rewriting originals that already match. **Stop safely** lets the current operation finish and verifies any write in progress. It does not undo completed restores.
6. The summary counts unique game files. Verified selections are cleared. Missing, failed and unfinished entries stay selected for review. After a connection loss, check the results before trying again. Your local mods, ZIPs and profiles remain available. To reapply them later, select them and use **Review → Repack selected**.

Bulk restore requires Shizuku and an existing catalog. A large selection may need considerable network data when originals are unavailable locally. New downloads for this action use temporary private storage. The single-file export option in the mod details remains available. For verified installs made with Beta 5 or later, Brown Lust II remembers alternate bundle destinations. Older versions did not record those destinations. For those older installs the selection uses the same catalog targets as the single-file restore.

[Review with 386 sample mods](docs/previews/restore-review.png) · [Confirm restore](docs/previews/restore-confirm.png)

## Test one install and restore after an access error

1. Close BrownDust II. In **Tools**, match the game’s texture quality and confirm that Shizuku is connected. **Test connection** checks read access to the top-level game folder.
2. Pick one mod in a group you are happy to return to its original state. To check the starting point, open the mod’s details and tap **Restore original → Prepare original → Check original**. This compares the actual game file without changing it. If it differs, the group may already contain a mod. Pick a different group for a clean test. If it matches, close the dialog.
3. Select that mod and tap **Review → Repack selected → Check game files**. Read the result. If the file can be edited and you want to apply the export, tap **Copy batch to game**. Wait for **Mods copied**. **Mods verified** means the target already matched the repacked file.
4. If you launched the game to check the result, close it again. Open the same mod at the same texture quality. Tap **Restore original → Prepare original → Check original**. **Original verified** means the cache file already matches that original. If it differs and you want to remove every mod in this target group, tap **Copy original to game**. Wait for **Original restored**.
5. If a check reports a missing file, confirm the quality and game version. Load the costume in the game, let any downloads finish, close the game and check again. If Android denies both creating and editing files, keep the export. Repeating the command used for staged copies may encounter the same restriction. Use **Copy error details** in the dialog or **Tools → Copy transfer details** to see the last transfer and last check, stored separately on your phone.

## What happens during a copy

The private transfer worker sends only the current export in bounded blocks to the authorized Shizuku service. Brown Lust II skips files that already match. The file check compares the size and SHA-256 of each target. For a differing file it also tries to open it for editing without creating, truncating or writing anything. This cannot guarantee Android will allow a later write.

Brown Lust II first tries to verify a temporary file beside the destination and replace it atomically. If Android refuses that temporary file or the replacement, Brown Lust II can update an existing, writable game file in place. It saves and verifies both the incoming data and the previous file in a unique subfolder of `Download/BDroidStudio/Recovery/` before changing the game file. This needs enough free space for both. It checks the result and attempts to restore the previous bytes if an update fails.

Keep Brown Lust II open until verification finishes. An in-place write can be interrupted by losing power or stopping the process. A successful update or verified rollback normally removes the temporary backup. If rollback cannot be verified, keep the game closed and save the recovery folder with its `__data` and `target.txt` files. Never copy the whole recovery directory into the game. A batch can partially complete. Lost replies never trigger automatic retries. Use the check for the same target to find out what is currently installed.

## Start here

1. Install the Brown Lust II APK on an ARM64 Android device. Open **Browse characters** for a first look at the 215 bundled costumes. This works before granting folder access.
2. Under **Mods**, tap **Choose mods folder**. Select the folder containing your mod ZIPs and unzipped mod subfolders. Use a dedicated directory such as `Documents/BD2Mods`. Pick the parent of the individual mods. The game data folder is a separate location.
3. Allow folder access. The first scan needs internet to retrieve game metadata for the Android resolver. For an existing folder you may need to grant access again after a storage change. To switch folders, use **Tools → Mods folder**.
4. Set **Tools → Texture quality** to match the game. Brown Lust II supports SD, HD and FHD, with optional ASTC compression. Choose **Import ZIP** or the **+** button to copy a new archive into your selected folder. Duplicate names are refused.
5. Check a mod to select it. Use the overflow menu for details, or long-press a row for the existing Spine preview. **Profiles → Save selection** saves the chosen set in the current folder's profile list. Load a profile to reselect available files. Moving or renaming files may change their Android document IDs.
6. Tap **Review** to inspect the full selection across filters. Shared target groups are flagged because two mods can replace the same asset. Remove unwanted entries before pressing **Repack selected**. The app exports a batch first. Pink circles track the selection. Green ticks indicate verified installs.

## Transfer and restore

Use only trusted mods you have permission to use. Keep backups of your mod sources and any files you want to restore. Close the game before copying. Start with one nonessential mod and inspect the export and any warnings first.

On Android 10 and later each repack or single-file restore export is staged in its own `Download/BDroidStudio/<batch>/Shared/` directory. Android 8 and 9 use the app-specific external Downloads directory. The result dialog shows the path. New batches leave previous exports in place. Remove old batches yourself when you no longer need them.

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

Use **Restore original** in a mod's details to export the original target bundle. Applying it replaces every modification in that target group. For standard Android mods, **Merge Spine** modifies the selected unzipped folder in place after confirmation. For PC skins use **Repack selected** to merge in temporary storage. Back it up before merging.

## Finding mods

- Search by name, costume, asset ID or author. Combine fields such as `character:diana type:cutscene`, `author:h.coel`, `costume:witch` or `mod:idle`. The author comes from filename tags. The Modified value comes from the Android file provider.
- **Select shown** acts on the visible results that have a known destination. **Needs review** helps locate archives with unresolved destinations. Look for lowercase game asset names and matching image references inside the atlas. Try **Tools → Refresh game catalog** with a working connection if files remain unresolved.
- The **Characters** tab groups matched mods by costume. Grid and list views include availability, mod type, release sorting, element, character and collaboration filters. A card's count reflects files in the folder. The gallery is a snapshot from the supplied PC project. It does not read account ownership or unlock content. A new costume may be absent from the gallery while its mods still appear in **Mods**.
- Phones use floating bottom tabs. Tap the active Mods or Characters tab again to scroll to the top. Wide screens switch to a side rail or a full sidebar. Large tablets also show a table and persistent gallery filters.

## Screen previews

These renders use sample rows from the UI tests. The installed app starts with your own folder and no sample mods.

[First launch](docs/previews/first.png) · [Mods](docs/previews/mods.png) · [Characters](docs/previews/characters.png) · [Profiles](docs/previews/profiles.png) · [Tools](docs/previews/tools.png) · [541 selections](docs/previews/bulk-phone.png) · [Landscape](docs/previews/landscape.png) · [Tablet](docs/previews/tablet.png) · [Wide mod table](docs/previews/wide-mods.png) · [Small phone](docs/previews/small.png)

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

Find the debug package at `app/build/outputs/apk/debug/app-debug.apk`. For a separately signed release, supply your own KEYSTORE_PATH, KEYSTORE_PASSWORD, KEY_ALIAS and KEY_PASSWORD as environment variables and run the wrapper with `:app:assembleRelease`. Keep the key private. A differently signed package cannot update the distributed beta in place. Add `-PstudioCuts=true` to the Gradle command to build the separate Cuts application ID. Omit this option for the standard Studio ID.

The host tests cover real read-only directory and file permissions, backup failures, incomplete writes, rollback and retained recovery files. The Robolectric tests run on Android API 34 with local fixtures. Transfer tests simulate a disconnected worker, same-file detection, read-only comparison, exact block copies, interrupted streams, and post-copy checks. A real Shizuku process and the phone's storage policies must be checked on the device. They cover launching without a folder, artwork and identifier lookup, search, filters, selection, review, profile entry and storage, ZIP import, duplicate refusal, selection retention, distinct output folders and adaptive layouts. They also render the UI into `app/build/studio-renders/`. A physical-device check is still required for the Android folder picker, native texture libraries, network downloads, live repacking, WebView animations, game launch and Shizuku transfer. Native binaries supplied by the Android project limit this build to ARM64. The bundled native libraries use 4 KB alignment. Devices requiring 16 KB memory pages may need Android compatibility support.

Run the Python scanner tests with `python3 -B -m unittest discover -s app/src/test/python`. The independent host check `python3 -B app/src/test/python/verify_pc_bundle.py` creates synthetic Android UnityFS containers, repacks them and reads them back using the bundled UnityPy library. It needs host Pillow, attrs, Brotli, lz4 and fsspec. It uses raw RGBA pixels and supplies a placeholder for the Android-only texture decoder. It does not test ARM64 compression or real game content.

Run `node app/src/test/js/test_cut_choices.cjs` to test the viewer controls with a simulated document. For a matching local cutscene folder containing an atlas, PNG and skeleton with the A and B variants, run `python3 -B app/src/test/python/verify_animation_bundle.py "/path/to/mod"`. The latter test also imports the main Python entry point and needs its host dependencies. It writes temporary fixtures and leaves the supplied folder intact.

Run `python3 -B app/src/test/python/verify_installed_assets.py` with the same host dependencies to exercise automatic matching. Pass the local cutscene folder as an optional argument to exercise V2 and V3 detection after a reset.

Detailed checks and both APK checksums are in [Build checks](docs/Build-checks.md).

## Changes and attribution

This edition replaces the primary Compose interface and navigation, adds the local wardrobe, folder-scoped selection profiles, ZIP import, persistent folder access, conflict review and isolated batch exports. It retains the Android project's Python resolver, repacker, preview and tools. Windows-specific loading, executable management and PC profile synchronization are outside this Android edition.

- BDroid X by Ark Repoleved. See [the original MIT notice](notices/BDroid-X-MIT.txt) and [archived upstream documentation](docs/upstream/README.md) for the original contributors and dependencies. Those instructions describe the earlier app.
- BD2ModManager by bruhnn. Created by @bruhnn. See [the PC project notice](notices/BD2ModManager-NOTICE.txt) and [GPL v3](LICENSE). The interface identifies Brown Lust II as a modified edition.
- The supplied game artwork, names, third-party libraries and binaries remain subject to their respective owners' rights and license terms. The software notices do not grant independent rights to the game artwork.
