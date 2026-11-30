package com.luxlunae.fabularium.storage

import android.content.Context
import java.io.File

/**
 * Resolves native shared library arguments passed to native `dlopen`.
 *
 * When `packaging.jniLibs.useLegacyPackaging = false` is active (the default
 * for 16 KB page-aligned uncompressed `.so` delivery), Android does not extract
 * shared libraries to `applicationInfo.nativeLibraryDir`. Passing the library
 * soname (`"lib<name>.so"`) allows Android's linker on API 26+ to load directly
 * from the APK.
 */
object NativeLibraryResolver {

    @JvmStatic
    fun resolveSharedLibraryArg(context: Context, shortName: String): String {
        return resolveSharedLibraryArg(
            nativeLibraryDir = context.applicationInfo?.nativeLibraryDir,
            shortName = shortName,
            fileExists = { it.exists() }
        )
    }

    @JvmStatic
    internal fun resolveSharedLibraryArg(
        nativeLibraryDir: String?,
        shortName: String,
        fileExists: (File) -> Boolean
    ): String {
        val trimmed = shortName.trim()
        require(trimmed.isNotEmpty()) { "Library short name must not be blank" }
        val libFileName = if (trimmed.startsWith("lib") && trimmed.endsWith(".so")) {
            trimmed
        } else {
            "lib$trimmed.so"
        }

        if (!nativeLibraryDir.isNullOrBlank()) {
            val extracted = File(nativeLibraryDir, libFileName)
            if (fileExists(extracted)) {
                return extracted.absolutePath
            }
        }
        return libFileName
    }
}
