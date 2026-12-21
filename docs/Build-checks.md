# BDroid X Studio 2.0.0-beta4

The Android release was assembled with Gradle 8.14.2, JDK 17, SDK 34, Kotlin 1.9.0 and Chaquopy 15.0.1. The archive excludes signing keys and build caches. Studio has an independent beta signature.

## Signed APK checks

- Package ID `com.example.bd2modmanager.studio`, version code 20003, Android API 26 minimum, API 34 target, ARM64
- APK SHA-256 `38f702ecee2f17bc5402a9e7b0eb375477dfd04e9c0fcd01f8b8ddba50aaddd9`
- Signing certificate SHA-256 `0f58bd6dcc6a57ce3c5c77faebd98be427d049d78471d9ff871089097c5ee3ca`
- Android APK signature v2 and four-byte ZIP alignment passed. The release archive passed its CRC check.
- All 215 head icons, 215 portraits, the banner and the gallery data in the APK matched the source files byte for byte.
- The package includes the ARM64 ASTC encoder, texture decoder, embedded Python modules, and both Spine viewer pages.

## File transfer and Android UI tests

All 43 tests passed. Ten host tests use temporary files, including real POSIX permission restrictions and simulated write failures. The other tests use Robolectric on Android API 34. One test applies and restores a sample file with temporary file creation denied, checking both results against the prepared bytes. The storage tests use a local test provider with cached resolver data. The UI tests use sample mod rows. The file transfer and manual shell tests used isolated temporary files. Worker disconnects were simulated using a test double. No physical device was attached. No real game files were used.

- `deniedTempWithMissingFileDoesNotInventNewFile`
- `actualReadOnlyFileAndDirectoryRefuseChange`
- `deniedTempBackupSupportsShorterAndLargerBundles`
- `actualReadOnlyDirectoryWithWritableFileWorks`
- `lostHandleRetainsRecoveryFileAndTarget`
- `destinationSymlinkIsRefused`
- `backupRefusesIncompleteOrChangedExports`
- `deniedRenameUsesVerifiedStagedBytes`
- `failureToBackUpLeavesFileIntact`
- `writeFailureAfterPartialUpdateRestoresExactBackup`
- `browseBeforeChoosingFolder`
- `importAndRefuseDuplicate`
- `cacheSelectionAndProfileStorage`
- `toolsAndProfiles`
- `tablet`
- `smallWindow`
- `firstRun`
- `phoneBrowser`
- `allArtworkAndIdentifiers`
- `separateBatches`
- `filtersAndMissingProfiles`
- `landscape`
- `filterAndSelectionScope`
- `verificationFailsIfDataChangesAfterCopy`
- `blockReaderMakesAnExactCopyAndSkipsRepeat`
- `oversizedStreamKeepsOldFile`
- `lostReplyDoesNotRepeatWriteAndCompareCanConfirm`
- `checkModsIsReadOnlyAcrossMixedResults`
- `transferCheckAndCompareAreReadOnly`
- `directRestoreButtonShowsProgressAndThenSuccess`
- `deniedRestoreHasNoBlindRetryOrSameCommand`
- `lastTransferSurvivesNewRecordInstance`
- `applyOneModAndRestoreSameTargetWithTempCreationDenied`
- `checkGameFilesDoesNotStartCopyAndRecognizesMatch`
- `restoreUiKeepsDialogAcrossCheckCopyAndLostProcess`
- `directBatchButtonShowsProgressAndThenSuccess`
- `deniedTempWithRemoteStreamVerifiesOnBothSides`
- `retryRestoreAndOptionalCommand`
- `truncatedOrChangedExportKeepsOriginalAndCanRetry`
- `missingGameAndInvalidTargets`
- `fallbackUsesTheExactBatchAndVerifiesBeforeReplacing`
- `repackKeepsAccessAndCopySeparate`
- `renamedFileViaDescriptorAndUnrelatedFiles`

See the README for features that require physical device testing.

## Embedded Python package versions

The release used the cached Python dependency tree from the previous build. The Python source and dependency specifications are unchanged. Future dependency resolution may produce different versions.

```text
Brotli==1.0.7
Pillow==9.2.0
attrs==25.3.0
beautifulsoup4==4.15.0
certifi==2026.11.20
chaquopy_freetype==2.9.1
chaquopy_libcxx==180000
chaquopy_libjpeg==1.5.3
charset_normalizer==3.5.3
fsspec==2025.3.0
idna==3.15
lz4==4.3.2
protobuf==5.29.6
requests==2.32.4
soupsieve==2.7
tqdm==4.70.1
typing_extensions==4.13.2
urllib3==2.2.3
```
