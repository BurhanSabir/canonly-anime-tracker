package com.canonly.app.ui.viewmodel

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.canonly.app.data.AnimeRepository
import com.canonly.app.data.importing.ListImportWorker
import com.canonly.app.data.jikan.EpisodeGuideRepository
import com.canonly.app.data.sync.AccountSyncController
import com.canonly.app.data.sync.AuthUser
import com.canonly.app.data.sync.DeleteAccountResult
import com.canonly.app.data.sync.GoogleAuthResult
import com.canonly.app.data.sync.NoOpAccountSyncController
import com.canonly.app.data.sync.SyncState
import com.canonly.app.data.watchlist.WatchlistRepository
import com.canonly.app.model.AppPreferences
import com.canonly.app.model.EpisodeType
import com.canonly.app.model.WatchStatus
import com.canonly.app.notifications.CanonlyNotifier
import com.canonly.app.notifications.NotificationPreferences
import com.canonly.app.notifications.NotificationPreferencesStore
import com.canonly.app.notifications.NotificationScheduler
import java.io.File
import java.util.UUID
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class ImportSourceTab(val label: String) {
    ANILIST("AniList"),
    MYANIMELIST("MyAnimeList")
}

data class ListImportUiState(
    val isSheetOpen: Boolean = false,
    val selectedSource: ImportSourceTab = ImportSourceTab.ANILIST,
    val anilistUsername: String = "",
    val selectedMalFileName: String? = null,
    val selectedMalUriString: String? = null,
    val isRunning: Boolean = false,
    val processedCount: Int = 0,
    val totalCount: Int = 0,
    val phaseText: String = "",
    val summaryMessage: String? = null,
    val errorMessage: String? = null
) {
    val showBanner: Boolean
        get() = !isSheetOpen && (isRunning || summaryMessage != null || errorMessage != null)
}

data class ProfileUiState(
    val totalWatchlistCount: Int = 0,
    val totalEpisodesWatched: Int = 0,
    val totalFillerSkipped: Int = 0,
    val totalHoursSaved: Int = 0,
    val preferences: AppPreferences = AppPreferences(),
    val notificationsEnabled: Boolean = true,
    val authUser: AuthUser? = null,
    val syncState: SyncState = SyncState.IDLE,
    val isAuthBusy: Boolean = false,
    val showSignOutUnsyncedDialog: Boolean = false,
    val showDeleteAccountDialog: Boolean = false,
    val importState: ListImportUiState = ListImportUiState()
)

class ProfileViewModel(
    private val repository: AnimeRepository,
    private val watchlistRepository: WatchlistRepository,
    private val accountSyncController: AccountSyncController = NoOpAccountSyncController,
    private val episodeGuideRepository: EpisodeGuideRepository? = null,
    private val notificationPreferencesStore: NotificationPreferencesStore? = null,
    private val appContext: Context? = null
) : ViewModel() {

    private val showSignOutUnsyncedFlow = MutableStateFlow(false)
    private val showDeleteAccountFlow = MutableStateFlow(false)
    private val importUiFlow = MutableStateFlow(ListImportUiState())
    private var trackedImportWorkId: UUID? = null

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val events: SharedFlow<String> = _events.asSharedFlow()

    val uiState: StateFlow<ProfileUiState> = combine(
        combine(watchlistRepository.entries.map { it.size }, watchlistRepository.stats, ::Pair),
        combine(
            repository.preferences,
            notificationPreferencesStore?.preferencesFlow ?: flowOf(NotificationPreferences())
        ) { prefs, notifPrefs ->
            prefs to notifPrefs
        },
        combine(
            accountSyncController.authUser,
            accountSyncController.syncState,
            accountSyncController.isAuthBusy
        ) { authUser, syncState, isAuthBusy ->
            Triple(authUser, syncState, isAuthBusy)
        },
        combine(
            showSignOutUnsyncedFlow,
            showDeleteAccountFlow,
            importUiFlow
        ) { showSignOut, showDelete, importState ->
            Triple(showSignOut, showDelete, importState)
        }
    ) { (listSize, stats), (prefs, notifPrefs), (authUser, syncState, isAuthBusy), (showSignOut, showDelete, importState) ->
        ProfileUiState(
            totalWatchlistCount = listSize,
            totalEpisodesWatched = stats.totalEpisodesWatched,
            totalFillerSkipped = stats.totalFillerSkipped,
            totalHoursSaved = stats.totalHoursSaved,
            preferences = prefs,
            notificationsEnabled = notifPrefs.notificationsEnabled,
            authUser = authUser,
            syncState = syncState,
            isAuthBusy = isAuthBusy,
            showSignOutUnsyncedDialog = showSignOut,
            showDeleteAccountDialog = showDelete,
            importState = importState
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ProfileUiState())

    init {
        observeListImportWork()
    }

    private fun observeListImportWork() {
        val ctx = appContext ?: return
        val wm = runCatching { WorkManager.getInstance(ctx.applicationContext) }.getOrNull() ?: return
        viewModelScope.launch {
            wm.getWorkInfosForUniqueWorkFlow(ListImportWorker.UNIQUE_WORK_NAME).collect { workInfos ->
                val info = workInfos.firstOrNull() ?: return@collect
                if (info.state == WorkInfo.State.ENQUEUED || info.state == WorkInfo.State.RUNNING) {
                    trackedImportWorkId = info.id
                }
                if (trackedImportWorkId != info.id) return@collect

                when (info.state) {
                    WorkInfo.State.ENQUEUED,
                    WorkInfo.State.BLOCKED -> {
                        importUiFlow.update {
                            it.copy(
                                isRunning = true,
                                phaseText = "Preparing import\u2026",
                                summaryMessage = null,
                                errorMessage = null
                            )
                        }
                    }
                    WorkInfo.State.RUNNING -> {
                        val processed = info.progress.getInt(ListImportWorker.KEY_PROCESSED, 0)
                        val total = info.progress.getInt(ListImportWorker.KEY_TOTAL, 0)
                        val phase = info.progress.getString(ListImportWorker.KEY_PHASE).orEmpty()
                        importUiFlow.update {
                            it.copy(
                                isRunning = true,
                                processedCount = processed,
                                totalCount = total,
                                phaseText = phase.ifBlank {
                                    if (total > 0) "Importing $processed of $total" else "Importing\u2026"
                                },
                                summaryMessage = null,
                                errorMessage = null
                            )
                        }
                    }
                    WorkInfo.State.SUCCEEDED -> {
                        val summary = info.outputData.getString(ListImportWorker.KEY_SUMMARY)
                            ?: "Import complete"
                        importUiFlow.update {
                            it.copy(
                                isRunning = false,
                                processedCount = it.totalCount,
                                summaryMessage = summary,
                                errorMessage = null
                            )
                        }
                    }
                    WorkInfo.State.FAILED -> {
                        val error = info.outputData.getString(ListImportWorker.KEY_ERROR_MESSAGE)
                            ?: "Import failed. Try again."
                        importUiFlow.update {
                            it.copy(
                                isRunning = false,
                                errorMessage = error
                            )
                        }
                    }
                    WorkInfo.State.CANCELLED -> {
                        importUiFlow.update {
                            it.copy(
                                isRunning = false
                            )
                        }
                    }
                }
            }
        }
    }

    fun openImportSheet() {
        importUiFlow.update { it.copy(isSheetOpen = true) }
    }

    fun dismissImportSheet() {
        importUiFlow.update { it.copy(isSheetOpen = false) }
    }

    fun dismissImportBanner() {
        importUiFlow.update {
            it.copy(
                summaryMessage = null,
                errorMessage = null
            )
        }
    }

    fun selectImportSource(source: ImportSourceTab) {
        importUiFlow.update {
            it.copy(selectedSource = source, errorMessage = null)
        }
    }

    fun onAniListUsernameChanged(username: String) {
        importUiFlow.update {
            it.copy(anilistUsername = username, errorMessage = null)
        }
    }

    fun onMalFilePicked(uri: Uri?) {
        val ctx = appContext ?: return
        if (uri == null) return
        val fileName = resolveDisplayName(ctx, uri)
        val lowerName = fileName.orEmpty().lowercase()
        val uriLower = uri.toString().lowercase()
        val isXmlOrGzip = lowerName.endsWith(".xml") ||
            lowerName.endsWith(".xml.gz") ||
            lowerName.endsWith(".gz") ||
            uriLower.endsWith(".xml") ||
            uriLower.endsWith(".xml.gz") ||
            (ctx.contentResolver.getType(uri)?.let { mime ->
                mime.contains("xml", ignoreCase = true) || mime.contains("gzip", ignoreCase = true)
            } == true)

        if (!isXmlOrGzip) {
            importUiFlow.update {
                it.copy(
                    errorMessage = "Choose a MyAnimeList .xml or .xml.gz export file",
                    selectedMalFileName = fileName,
                    selectedMalUriString = null
                )
            }
            return
        }

        importUiFlow.update {
            it.copy(
                selectedMalFileName = fileName ?: "mal_export.xml",
                selectedMalUriString = uri.toString(),
                errorMessage = null,
                summaryMessage = null
            )
        }
    }

    fun startAniListImport() {
        val ctx = appContext ?: return
        val username = importUiFlow.value.anilistUsername.trim()
        if (username.isEmpty()) {
            importUiFlow.update { it.copy(errorMessage = "Enter your AniList username") }
            return
        }
        importUiFlow.update {
            it.copy(
                isRunning = true,
                processedCount = 0,
                totalCount = 0,
                phaseText = "Fetching AniList list\u2026",
                summaryMessage = null,
                errorMessage = null
            )
        }
        trackedImportWorkId = ListImportWorker.enqueueAniListImport(ctx, username)
    }

    fun startMalImport() {
        val ctx = appContext ?: return
        val state = importUiFlow.value
        val uriStr = state.selectedMalUriString ?: run {
            importUiFlow.update { it.copy(errorMessage = "Pick your MAL .xml or .xml.gz file first") }
            return
        }
        val uri = Uri.parse(uriStr)
        val fileName = state.selectedMalFileName

        importUiFlow.update {
            it.copy(
                isRunning = true,
                processedCount = 0,
                totalCount = 0,
                phaseText = "Preparing MyAnimeList file\u2026",
                summaryMessage = null,
                errorMessage = null
            )
        }

        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val tempFile = copyUriToTempImportFile(ctx, uri, fileName)
            if (tempFile == null) {
                importUiFlow.update {
                    it.copy(
                        isRunning = false,
                        errorMessage = "Could not open the selected file. Try picking it again."
                    )
                }
                return@launch
            }
            trackedImportWorkId = ListImportWorker.enqueueMalImport(
                context = ctx,
                tempFilePath = tempFile.absolutePath,
                fileUriString = uriStr,
                fileNameHint = fileName
            )
        }
    }

    private fun copyUriToTempImportFile(context: Context, uri: Uri, fileName: String?): File? {
        return runCatching {
            val dir = File(context.cacheDir, "imports").apply { mkdirs() }
            val ext = if (fileName?.endsWith(".gz", ignoreCase = true) == true) ".xml.gz" else ".xml"
            val outFile = File(dir, "mal_import_${System.currentTimeMillis()}$ext")
            context.contentResolver.openInputStream(uri)?.use { input ->
                outFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            } ?: return null
            outFile
        }.getOrNull()
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) cursor.getString(idx) else null
                    } else null
                }
        }.getOrNull() ?: uri.lastPathSegment
    }

    fun signInWithGoogle(activityContext: Context) {
        viewModelScope.launch {
            when (val result = accountSyncController.signInWithGoogle(activityContext)) {
                is GoogleAuthResult.Error -> _events.tryEmit(result.message)
                is GoogleAuthResult.Success, GoogleAuthResult.Cancelled -> Unit
            }
        }
    }

    fun requestSignOut() {
        viewModelScope.launch {
            if (watchlistRepository.hasPendingSync()) {
                showSignOutUnsyncedFlow.value = true
            } else {
                accountSyncController.signOut()
            }
        }
    }

    fun confirmSignOutAnyway() {
        showSignOutUnsyncedFlow.value = false
        viewModelScope.launch {
            accountSyncController.signOut()
        }
    }

    fun dismissSignOutDialog() {
        showSignOutUnsyncedFlow.value = false
    }

    fun requestDeleteAccount() {
        showDeleteAccountFlow.value = true
    }

    fun confirmDeleteAccount(activityContext: Context) {
        showDeleteAccountFlow.value = false
        viewModelScope.launch {
            when (val result = accountSyncController.deleteAccount(activityContext)) {
                DeleteAccountResult.Success -> _events.tryEmit("Account and local list deleted")
                DeleteAccountResult.Cancelled -> _events.tryEmit("Account not deleted")
                is DeleteAccountResult.Error -> _events.tryEmit(result.message)
            }
        }
    }

    fun dismissDeleteAccountDialog() {
        showDeleteAccountFlow.value = false
    }

    fun retrySyncNow() {
        accountSyncController.triggerManualSync()
    }

    fun toggleNightMode() = repository.toggleNightMode()
    fun toggleSkipFiller() = repository.toggleSkipFiller()
    fun toggleHideEpisodeTitles() = repository.toggleHideEpisodeTitles()

    fun setEpisodeNotificationsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            notificationPreferencesStore?.setNotificationsEnabled(enabled)
            appContext?.let { NotificationScheduler.syncMasterSchedule(it, enabled) }
        }
    }

    fun onNotificationPermissionDenied() {
        viewModelScope.launch {
            notificationPreferencesStore?.setNotificationsEnabled(false)
            appContext?.let { NotificationScheduler.cancelAllScheduledAlerts(it) }
            _events.tryEmit("Allow notifications in Settings to receive episode alerts")
        }
    }

    fun sendDebugTestNotification() {
        val ctx = appContext ?: return
        if (!CanonlyNotifier.hasNotificationPermission(ctx)) {
            _events.tryEmit("Allow notifications in Settings to receive episode alerts")
            return
        }
        viewModelScope.launch {
            val entries = watchlistRepository.getEntries()
            val targetEntry = entries.firstOrNull { it.watchStatus == WatchStatus.WATCHING } ?: entries.firstOrNull()
            val anilistId = targetEntry?.anilistId ?: 113415
            val title = targetEntry?.title ?: "Jujutsu Kaisen"
            val nextEp = (targetEntry?.currentEpisode ?: 4) + 1
            val guide = episodeGuideRepository?.getMergedGuideEpisodes(anilistId).orEmpty()
            val epType = guide.firstOrNull { it.number == nextEp }?.type ?: EpisodeType.CANON
            val skipFiller = uiState.value.preferences.skipFillerEnabled
            val posted = CanonlyNotifier.postEpisodeNotification(
                context = ctx,
                anilistId = anilistId,
                title = title,
                episodeNumber = nextEp,
                isFillerOrRecap = epType != EpisodeType.CANON,
                skipFillerEnabled = skipFiller
            )
            if (posted) {
                _events.tryEmit("Test notification sent for $title · Ep $nextEp")
            }
        }
    }
}
