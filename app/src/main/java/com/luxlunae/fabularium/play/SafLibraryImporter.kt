package com.luxlunae.fabularium.play

import android.content.Context
import android.net.Uri
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.luxlunae.fabularium.storage.FabulariumStorageManager
import com.luxlunae.fabularium.storage.SafImportBatchResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer

/**
 * Coordinates SAF document/folder imports with staging in app-private storage
 * and Treaty of Babel metadata indexing into [IFictionDbHelper].
 */
object SafLibraryImporter {

    fun interface Callback {
        fun onComplete(batchResult: SafImportBatchResult, indexedCount: Int)
    }

    @JvmStatic
    fun importAndIndexStoriesAsync(
        owner: LifecycleOwner,
        context: Context,
        dbHelper: IFictionDbHelper?,
        uris: List<Uri>,
        callback: Callback
    ) {
        val appContext = context.applicationContext
        owner.lifecycleScope.launch {
            val batch = FabulariumStorageManager.importStoriesFromUris(appContext, uris)
            val indexedCount = indexStagedFiles(appContext, dbHelper, batch.importedFiles)
            callback.onComplete(batch, indexedCount)
        }
    }

    private suspend fun indexStagedFiles(
        appContext: Context,
        dbHelper: IFictionDbHelper?,
        files: List<File>
    ): Int = withContext(Dispatchers.IO) {
        if (dbHelper == null || files.isEmpty()) {
            return@withContext 0
        }
        val buffer = ByteBuffer.allocateDirect(2_000_000)
        var count = 0
        for (file in files) {
            if (file.isFile) {
                buffer.clear()
                IFictionDbHelper.addGameMetaData(appContext, file, dbHelper, buffer, null)
                count++
            }
        }
        count
    }
}
