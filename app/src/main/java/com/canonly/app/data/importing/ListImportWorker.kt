package com.canonly.app.data.importing

import android.content.Context
import android.net.Uri
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.canonly.app.R
import com.canonly.app.analytics.CanonlyAnalytics
import com.canonly.app.data.CanonlyContainer
import com.canonly.app.data.anilist.AniListPrivateListException
import com.canonly.app.data.anilist.AniListRateLimitException
import com.canonly.app.data.anilist.AniListUserNotFoundException
import com.canonly.app.util.CanonlyLogger
import kotlinx.coroutines.CancellationException
import java.io.File
import java.io.IOException
import java.util.UUID

class ListImportWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        CanonlyContainer.init(applicationContext)
        val source = inputData.getString(KEY_SOURCE) ?: return failureData("Choose an import source")
        val engine = WatchlistImportEngine(
            remoteDataSource = CanonlyContainer.aniListDataSource,
            watchlistRepository = CanonlyContainer.watchlistRepository,
            contentFilter = CanonlyContainer.contentFilter
        )

        val tempFilePath = inputData.getString(KEY_TEMP_FILE_PATH)
        return try {
            val summary = when (source) {
                SOURCE_ANILIST -> {
                    val username = inputData.getString(KEY_ANILIST_USERNAME).orEmpty().trim()
                    if (username.isEmpty()) {
                        return failureData("Enter an AniList username")
                    }
                    setProgress(workDataOf(KEY_PROCESSED to 0, KEY_TOTAL to 0, KEY_PHASE to "Fetching AniList list\u2026"))
                    engine.importFromAniList(username) { processed, total ->
                        if (shouldReport(processed, total)) setProgress(
                            workDataOf(
                                KEY_PROCESSED to processed,
                                KEY_TOTAL to total,
                                KEY_PHASE to if (total > 0) "Importing $processed of $total" else "Importing\u2026"
                            )
                        )
                    }
                }
                SOURCE_MAL -> {
                    val fileNameHint = inputData.getString(KEY_FILE_NAME_HINT)
                    val malEntries = openMalInputStream(tempFilePath, inputData.getString(KEY_FILE_URI))?.use { stream ->
                        setProgress(workDataOf(KEY_PROCESSED to 0, KEY_TOTAL to 0, KEY_PHASE to "Reading MyAnimeList file\u2026"))
                        MalXmlParser.parse(stream, fileNameHint)
                    } ?: return failureData("Could not read the selected file")

                    if (malEntries.isEmpty()) {
                        return failureData("No anime entries found in this export file")
                    }

                    setProgress(
                        workDataOf(
                            KEY_PROCESSED to 0,
                            KEY_TOTAL to malEntries.size,
                            KEY_PHASE to "Matching ${malEntries.size} anime on AniList\u2026"
                        )
                    )
                    engine.importFromMalEntries(malEntries) { processed, total ->
                        if (shouldReport(processed, total)) setProgress(
                            workDataOf(
                                KEY_PROCESSED to processed,
                                KEY_TOTAL to total,
                                KEY_PHASE to "Importing $processed of $total"
                            )
                        )
                    }
                }
                else -> return failureData("Unknown import source")
            }

            CanonlyAnalytics.logImportDone(
                source = source,
                importedCount = summary.importedCount
            )
            Result.success(
                workDataOf(
                    KEY_IMPORTED to summary.importedCount,
                    KEY_ALREADY_IN_LIST to summary.alreadyInListCount,
                    KEY_NOT_SUPPORTED to summary.notSupportedCount,
                    KEY_NOT_FOUND to summary.notFoundCount,
                    KEY_SUMMARY to summary.formatMessage()
                )
            )
        } catch (e: AniListPrivateListException) {
            failureData(applicationContext.getString(R.string.import_anilist_private_error))
        } catch (e: AniListUserNotFoundException) {
            failureData("AniList user not found. Check the username and try again.")
        } catch (e: AniListRateLimitException) {
            failureData("AniList rate limit reached. Wait a moment and try again.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            failureData("Import stopped. Check your internet connection and try again.")
        } catch (e: Exception) {
            CanonlyLogger.e("ListImport", "Import failed", e)
            failureData("This file could not be read. Export your list again and try once more.")
        } finally {
            if (!tempFilePath.isNullOrBlank()) {
                runCatching { File(tempFilePath).delete() }
            }
        }
    }

    /** Each report is written to storage, so a long list reports in steps, not for every anime. */
    private fun shouldReport(processed: Int, total: Int): Boolean =
        processed == 0 || processed == total || processed % PROGRESS_STEP == 0

    private fun openMalInputStream(tempPath: String?, uriString: String?) = when {
        !tempPath.isNullOrBlank() && File(tempPath).exists() -> File(tempPath).inputStream()
        !uriString.isNullOrBlank() -> applicationContext.contentResolver.openInputStream(Uri.parse(uriString))
        else -> null
    }

    private fun failureData(message: String): Result =
        Result.failure(Data.Builder().putString(KEY_ERROR_MESSAGE, message).build())

    companion object {
        const val UNIQUE_WORK_NAME = "canonly_list_import"

        private const val PROGRESS_STEP = 10

        const val KEY_SOURCE = "source"
        const val SOURCE_ANILIST = "anilist"
        const val SOURCE_MAL = "mal"

        const val KEY_ANILIST_USERNAME = "anilist_username"
        const val KEY_FILE_URI = "file_uri"
        const val KEY_TEMP_FILE_PATH = "temp_file_path"
        const val KEY_FILE_NAME_HINT = "file_name_hint"

        const val KEY_PROCESSED = "processed"
        const val KEY_TOTAL = "total"
        const val KEY_PHASE = "phase"

        const val KEY_IMPORTED = "imported"
        const val KEY_ALREADY_IN_LIST = "already_in_list"
        const val KEY_NOT_SUPPORTED = "not_supported"
        const val KEY_NOT_FOUND = "not_found"
        const val KEY_SUMMARY = "summary"
        const val KEY_ERROR_MESSAGE = "error_message"

        fun enqueueAniListImport(context: Context, username: String): UUID {
            val request = OneTimeWorkRequestBuilder<ListImportWorker>()
                .setInputData(
                    workDataOf(
                        KEY_SOURCE to SOURCE_ANILIST,
                        KEY_ANILIST_USERNAME to username.trim()
                    )
                )
                .build()
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniqueWork(UNIQUE_WORK_NAME, ExistingWorkPolicy.REPLACE, request)
            return request.id
        }

        fun enqueueMalImport(
            context: Context,
            tempFilePath: String?,
            fileUriString: String?,
            fileNameHint: String?
        ): UUID {
            val request = OneTimeWorkRequestBuilder<ListImportWorker>()
                .setInputData(
                    workDataOf(
                        KEY_SOURCE to SOURCE_MAL,
                        KEY_TEMP_FILE_PATH to tempFilePath,
                        KEY_FILE_URI to fileUriString,
                        KEY_FILE_NAME_HINT to fileNameHint
                    )
                )
                .build()
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniqueWork(UNIQUE_WORK_NAME, ExistingWorkPolicy.REPLACE, request)
            return request.id
        }
    }
}
