package com.luxlunae.fabularium.storage

import android.content.Context
import android.content.res.AssetManager
import com.luxlunae.fabularium.FabLogger
import com.luxlunae.glk.GLKConstants
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Installs bundled Inform / TADS3 / ADRIFT standard libraries and default `.ini` configs
 * into app-private storage on `Dispatchers.IO`, skipping destinations that already exist
 * unless [forceOverwrite] is true.
 */
object CoreAssetsInstaller {

    suspend fun ensureCoreAssets(context: Context, forceOverwrite: Boolean = false) = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val assets = appContext.assets
        val pairs = listOf(
            "inform/lib" to File(FabulariumStorageManager.resolveDir(appContext, GLKConstants.SUBDIR.LIB_INFORM).absolutePath),
            "inform/include" to File(FabulariumStorageManager.resolveDir(appContext, GLKConstants.SUBDIR.INCLUDE_INFORM).absolutePath),
            "tads3/lib" to File(FabulariumStorageManager.resolveDir(appContext, GLKConstants.SUBDIR.LIB_TADS3).absolutePath),
            "tads3/include" to File(FabulariumStorageManager.resolveDir(appContext, GLKConstants.SUBDIR.INCLUDE_TADS3).absolutePath),
            "adrift/StandardLibrary.amf" to File(
                FabulariumStorageManager.resolveDir(appContext, GLKConstants.SUBDIR.LIB_ADRIFT),
                "StandardLibrary.amf"
            ),
            "fab.ini" to File(FabulariumStorageManager.resolveDir(appContext, null), "fab.ini"),
            "keyboards.ini" to File(FabulariumStorageManager.resolveDir(appContext, null), "keyboards.ini")
        )

        for ((assetPath, dest) in pairs) {
            if (!forceOverwrite && hasExistingContent(dest)) {
                continue
            }
            copyAssetPath(assets, assetPath, dest)
        }
    }

    suspend fun resetConfigFiles(context: Context) = withContext(Dispatchers.IO) {
        val root = FabulariumStorageManager.resolveDir(context, null)
        File(root, "fab.ini").delete()
        File(root, "keyboards.ini").delete()
        ensureCoreAssets(context, forceOverwrite = false)
    }

    suspend fun resetAdriftLibrary(context: Context) = withContext(Dispatchers.IO) {
        val dir = FabulariumStorageManager.resolveDir(context, GLKConstants.SUBDIR.LIB_ADRIFT)
        File(dir, "StandardLibrary.amf").delete()
        ensureCoreAssets(context, forceOverwrite = false)
    }

    private fun hasExistingContent(target: File): Boolean {
        if (!target.exists()) return false
        return if (target.isDirectory) {
            (target.list()?.isNotEmpty()) == true
        } else {
            true
        }
    }

    private fun copyAssetPath(assets: AssetManager, assetPath: String, dest: File) {
        try {
            val children = assets.list(assetPath)
            if (!children.isNullOrEmpty()) {
                if (!dest.exists() && !dest.mkdirs()) {
                    FabLogger.warn("CoreAssetsInstaller: cannot create ${dest.absolutePath}")
                    return
                }
                for (child in children) {
                    copyAssetPath(assets, "$assetPath/$child", File(dest, child))
                }
            } else {
                val parent = dest.parentFile
                if (parent != null && !parent.exists() && !parent.mkdirs()) {
                    return
                }
                assets.open(assetPath).use { input ->
                    FileOutputStream(dest).use { output ->
                        input.copyTo(output, 8192)
                    }
                }
            }
        } catch (e: Exception) {
            FabLogger.error("CoreAssetsInstaller: failed copying '$assetPath': ${e.message}")
        }
    }
}
