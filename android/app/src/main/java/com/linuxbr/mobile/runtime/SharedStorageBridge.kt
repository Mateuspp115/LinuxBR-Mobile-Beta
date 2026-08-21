package com.linuxbr.mobile.runtime

import android.content.Context
import java.io.File

/** Diretório app-específico externo, exposto no rootfs em /mnt/shared sem permissões amplas. */
class SharedStorageBridge(context: Context) {
    private val directory = (context.getExternalFilesDir("linuxbr-shared") ?: File(context.filesDir, "linuxbr-shared")).apply { mkdirs() }

    fun sourceDirectory(): File = directory

    fun prootBindings(rootfs: File): Map<String, String> {
        File(rootfs, "mnt/shared").apply { mkdirs() }
        return mapOf(directory.absolutePath to "/mnt/shared")
    }
}
