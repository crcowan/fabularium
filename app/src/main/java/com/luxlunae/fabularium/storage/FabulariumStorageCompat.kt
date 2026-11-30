package com.luxlunae.fabularium.storage

import android.content.Context
import android.net.Uri
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import java.io.File

/**
 * Java-friendly coroutine interop helpers over [FabulariumStorageManager] for existing
 * Fragment / Dialog components before full Jetpack Compose UI migration in Phase 3.
 */
object FabulariumStorageCompat {

    fun interface StoriesImportCallback {
        fun onResult(result: SafImportBatchResult)
    }

    interface SaveImportCallback {
        fun onSuccess(stagedFile: File)
        fun onError(error: Throwable)
    }

    interface SaveExportCallback {
        fun onSuccess()
        fun onError(error: Throwable)
    }

    @JvmStatic
    fun importStoriesAsync(
        owner: LifecycleOwner,
        context: Context,
        uris: List<Uri>,
        callback: StoriesImportCallback
    ) {
        owner.lifecycleScope.launch {
            val result = FabulariumStorageManager.importStoriesFromUris(context, uris)
            callback.onResult(result)
        }
    }

    @JvmStatic
    fun stageSaveAsync(
        owner: LifecycleOwner,
        context: Context,
        targetDir: File,
        fileType: Int,
        uri: Uri,
        customBaseName: String?,
        callback: SaveImportCallback
    ) {
        owner.lifecycleScope.launch {
            try {
                val staged = FabulariumStorageManager.stageSaveFromUri(
                    context = context,
                    targetDir = targetDir,
                    fileType = fileType,
                    uri = uri,
                    customBaseName = customBaseName
                )
                callback.onSuccess(staged)
            } catch (t: Throwable) {
                callback.onError(t)
            }
        }
    }

    @JvmStatic
    fun exportFileAsync(
        owner: LifecycleOwner,
        context: Context,
        sourceFile: File,
        destinationUri: Uri,
        callback: SaveExportCallback
    ) {
        owner.lifecycleScope.launch {
            try {
                FabulariumStorageManager.exportFileToUri(context, sourceFile, destinationUri)
                callback.onSuccess()
            } catch (t: Throwable) {
                callback.onError(t)
            }
        }
    }
}
