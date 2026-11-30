package com.luxlunae.fabularium.storage

import org.junit.Assert.assertEquals
import org.junit.Test

class NativeLibraryResolverTest {

    @Test
    fun resolveSharedLibraryArg_usesSonameWhenUncompressedInApk() {
        val arg = NativeLibraryResolver.resolveSharedLibraryArg(
            nativeLibraryDir = "/data/app/mock/lib/arm64",
            shortName = "glulxe",
            fileExists = { false }
        )
        assertEquals("libglulxe.so", arg)
    }

    @Test
    fun resolveSharedLibraryArg_avoidsDoubleLibPrefix() {
        val arg = NativeLibraryResolver.resolveSharedLibraryArg(
            nativeLibraryDir = null,
            shortName = "libbocfel.so",
            fileExists = { false }
        )
        assertEquals("libbocfel.so", arg)
    }

    @Test
    fun resolveSharedLibraryArg_usesExtractedPathWhenPresentOnDisk() {
        val arg = NativeLibraryResolver.resolveSharedLibraryArg(
            nativeLibraryDir = "/data/app/mock/lib/arm64",
            shortName = "tads",
            fileExists = { file -> file.name == "libtads.so" }
        )
        assertTrueOrEquals("/data/app/mock/lib/arm64", "libtads.so", arg)
    }

    private fun assertTrueOrEquals(dir: String, name: String, actual: String) {
        val expected = java.io.File(dir, name).absolutePath
        assertEquals(expected, actual)
    }
}
