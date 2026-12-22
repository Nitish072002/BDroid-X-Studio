# Brown Lust II 2.0.0-beta10

The standard package and the side-by-side Cuts package have version code 20009. Both use the Studio beta certificate, target API 34 and support ARM64 from API 26. The Android build used Gradle 8.14.2, JDK 17, Build Tools 34.0.0 and cached Python dependencies. Both releases passed the APK v2 signature and ZIP alignment checks. All packaged viewer and catalog assets matched the source files. The provider authorities and AndroidX receiver permission follow each application ID.

| Package | APK SHA-256 |
| --- | --- |
| Cuts update | `f97f0ae8cc4a0de29ecf5d2af69f573c903e9e4f61de4bc5ba524712d476785c` |
| Studio update | `201ece57a9c6c7b2c4cf77ee1b5460dd36a1b0e0b435bf4170e524979967003e` |

## Interface and update checks

- Both launcher labels resolve to Brown Lust II. The package IDs, signing certificate and Android permission lists match the corresponding Beta 9 builds. Both version codes increased from 20008 to 20009.
- The Compose tests run with Robolectric on API 34. The screen previews use local fixtures at widths from 320 to 1152 dp, including landscape and a tablet. They cover the start screen, mods, character cards, profiles, settings, restore review and confirmation.
- The compact selection test selected 541 of 558 sample rows, opened Review and checked that both bulk actions were visible. Another test checked 386 selected entries sharing 300 targets and cancellation without repacking. The settings test exercised quality, compression, launch, navigation and the selection controls.
- The existing Python bytecode matches Beta 9. Comparisons ignore only the source timestamp field of the Python bytecode header. The new inspection module in each APK matches the tested Python 3.8 source.

## Installation detection and new mods

- Android tests exercised recovery starting without any receipts, a same-length variant change, a restore, deletion, an alternate target and a catalog change. The test worker rejects any request to write a game file. Additional tests checked cancellation, blocked reads, duplicate variants, unchanged misses, bounded reads, symlinks and a game file that changes mid-scan.
- Temporary UnityFS test bundles were built locally. The reader distinguished an original, a matching mod, a one-pixel difference, an identical duplicate, a PC texture remap and a PNG-only source. Both A_cut_v2 and A_cut_v3 were recognized without access to saved choices. The test compared the game file digest before and after inspection. The ASTC branch used simulated encoder output on the host.
- Twelve additional bundle comparisons covered ordinary Android and PC skin inputs, binary and JSON rigs, single-page textures, merged pages and separate pages. Input and game file checksums stayed the same after detection.
- Tests also covered a file appearing while the app was away, per-folder baselines, source badges surviving rescans and reopening, grouped PC packages, nested ZIP and folder staging, clearing on details, and the independent New and Installed filters.

## Animation compatibility

The source is based on Beta 9, including the supplied Fix 2 changes. The animation changes in the repacker preserve Fix 2’s page mapping and duplicate skeleton handling. Local testing used a user-supplied Spine 4.2.43 cutscene with 13 animations. The mod and game files are excluded from this distribution.

- Four generated UnityFS Android targets were repacked and reopened using the supplied skeleton, atlas and texture. The tests covered the default, V2, V3 and independent choices for two cutscenes. The new base animation matched the requested timeline bytes. With only the first cut changed, all 12 other animation blocks matched their source. Missing targets, a changed file and a missing version produced no output.
- The Python code packaged in both APKs produced matching V2 and V3 skeletons. The bundled Spine 4.2 JavaScript parser and runtime read the results without rendering. For each choice, bone transforms, slot state, draw order and events matched at all 151 sampled times across the five-second first cut. The second cut and the other tracks were also sampled, for 393 pose comparisons per choice.
- Both preview scripts passed interaction tests with a simulated document and player. Robolectric exercised Android preview navigation, saving and reloading, independent choices, reset, source conflicts, review and details. The 27 Python unit tests include Fix 2, binary edits, converted JSON, truncated input and stale selections. Four additional UnityFS tests exercise PC skin conversion and texture mapping.
- Both configurations passed the same 94 Android project tests. They include verified install indicators, Android storage simulations, selection, bulk restoration, interrupted transfers and the preview controls.

These checks used host fixtures and an Android simulation. They did not exercise a physical device, a live game cache, an Android WebView renderer, the native ARM64 compressor, a live Shizuku service or the game’s own camera and playback scripts. The host repacks used RGBA textures. Existing exports and choices use the same data formats.

## Android test names

- `absentAndAlreadyOriginalFilesAreSkipped`
- `accessFailureOrBadVerificationStopsTheBatch`
- `actualReadOnlyDirectoryWithWritableFileWorks`
- `actualReadOnlyFileAndDirectoryRefuseChange`
- `aliasedAppCacheUsesExistingOriginalWithoutDownloading`
- `aliasedFreshOriginalSurvivesVerificationAndCleansUp`
- `all386PassThroughAliasedCacheAndOriginalPreparation`
- `allArtworkAndIdentifiers`
- `applyOneModAndRestoreSameTargetWithTempCreationDenied`
- `arbitraryResponseCannotOverrideCatalogLength`
- `arrivalsAreFolderScopedPersistAcrossRestartsAndFollowSplitPackages`
- `backupRefusesIncompleteOrChangedExports`
- `blockReaderMakesAnExactCopyAndSkipsRepeat`
- `bothViewerPagesSaveOnlyFromLocalMainFrameAndReloadTheSelection`
- `brandAndSettingsStayConnected`
- `browseBeforeChoosingFolder`
- `cacheSelectionAndProfileStorage`
- `catalogReadsOnlySelectedQualityAndValidatedTargets`
- `checkGameFilesDoesNotStartCopyAndRecognizesMatch`
- `checkModsIsReadOnlyAcrossMixedResults`
- `compactBulkReviewWithRealisticCounts`
- `completeUnityBundleWithDifferentCatalogLength`
- `confirmBeforeRestoringSharedFileAndStopSafely`
- `deniedReadDoesNotReportAnEmptyVerifiedLibrary`
- `deniedRenameUsesVerifiedStagedBytes`
- `deniedRestoreHasNoBlindRetryOrSameCommand`
- `deniedTempBackupSupportsShorterAndLargerBundles`
- `deniedTempWithMissingFileDoesNotInventNewFile`
- `deniedTempWithRemoteStreamVerifiesOnBothSides`
- `destinationSymlinkIsRefused`
- `directBatchButtonShowsProgressAndThenSuccess`
- `directRestoreButtonShowsProgressAndThenSuccess`
- `disconnectAfterWriteDoesNotRetryOrClaimSuccess`
- `duplicateNamesAndUnsafePathsAreNeverStaged`
- `failureToBackUpLeavesFileIntact`
- `fallbackUsesTheExactBatchAndVerifiesBeforeReplacing`
- `fileUriReadsCurrentPrivateOriginalAndLeavesCacheIntact`
- `filterAndSelectionScope`
- `filtersAndMissingProfiles`
- `firstRun`
- `freshInstallRecoversOnlyMatchingSiblingsThenRechecksTheGame`
- `galleryTicksOnlyVerifiedKindsAndSurvivesSwitchingViews`
- `hiddenSelectionAndSharedWarningAreScoped`
- `importAndRefuseDuplicate`
- `incompleteAndShadowedVariantsNeverClaimInstallation`
- `independentCutsPersistAndResetWithoutChangingSiblings`
- `inspectionReadStagingPreservesNestedOrdinaryArchives`
- `interruptedAndAmbiguousInspectionsNeverEarnChecks`
- `landscape`
- `lastTransferSurvivesNewRecordInstance`
- `linkedDownloadFolderIsRejectedAndCleanupPreservesItsContents`
- `linksBelowPrivateRootCannotSupplyCachedOriginal`
- `lostHandleRetainsRecoveryFileAndTarget`
- `lostReplyDoesNotRepeatWriteAndCompareCanConfirm`
- `missingAssetAndDanglingAtlasPageAreRejected`
- `missingCatalogAndFailedDownloadKeepSelectionAndContinue`
- `missingGameAndInvalidTargets`
- `modDetailsAndReviewDisplayTheSavedCutWithoutClaimingInstallation`
- `nestedFolderReadsOnlyTheChosenDocumentAndSelectedPages`
- `newAndInstalledAreIndependentAndDetailsAcknowledgeTheBadge`
- `oversizedStreamKeepsOldFile`
- `partialTransfersOnlyReportVerifiedTargets`
- `phoneBrowser`
- `previewRejectsOtherFamiliesAndConflictingMods`
- `recoveryUsesTheActualAlternativeAndValidatesCatalogVersions`
- `renamedFileViaDescriptorAndUnrelatedFiles`
- `reopenRequiresSameCatalogQualityModRevisionAndActualBytes`
- `repackKeepsAccessAndCopySeparate`
- `repeatedPreparationFailuresStopWithoutWriting`
- `replacementAndBothRestoreModesRemoveOnlyAffectedTicks`
- `restore386SelectionsOncePerGroupLeavesUnselectedFilesAlone`
- `restoreFromCharactersShowsVerifiedOrPartialResult`
- `restoreSelectedStaysVisibleFor386AndCancelDoesNotRepack`
- `restoreUiKeepsDialogAcrossCheckCopyAndLostProcess`
- `retryRestoreAndOptionalCommand`
- `returningToTheAppDetectsANewSourceOnlyOnce`
- `scannerOutputSurvivesCacheAndRestoresIndependently`
- `selectionExportOrNonMatchingComparisonCannotMakeATick`
- `separateBatches`
- `smallWindow`
- `snapshotsAreBoundedAndCannotFollowLinksOrEscapeTheGame`
- `stopAfterFirstWriteVerifiesAndLeavesRemainder`
- `stopDuringPreparationDoesNotStartWriting`
- `successfulPreparationResetsFailureCount`
- `tablet`
- `toolsAndProfiles`
- `transferCheckAndCompareAreReadOnly`
- `truncatedOrChangedExportKeepsOriginalAndCanRetry`
- `truncatedUnityFileFailsEvenWhenCatalogSizeMatches`
- `unchangedMissesAreCachedUntilASourceOrGameFileChanges`
- `verificationFailsIfDataChangesAfterCopy`
- `verifiedFallbackSurvivesReopenAndRespectsRevisionAndQuality`
- `writeFailureAfterPartialUpdateRestoresExactBackup`
- `wrongVersionFailsEvenWithCompleteBundle`

## Embedded Python dependencies

The cached Python requirement archives match those in the corresponding Beta 9 APK. Dependency specifications remain unchanged.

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
