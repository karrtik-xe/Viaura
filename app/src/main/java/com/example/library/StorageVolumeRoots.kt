package com.example.util

import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import java.io.File

/**
 * Returns the shared-storage volume roots that Viaura can enumerate: internal storage plus every mounted SD card,
 * USB pen drive / OTG disk or other removable volume.
 *
 * Several sources are combined because no single one is reliable on every phone:
 *  1. the primary external storage,
 *  2. StorageManager volumes (Android 11+ exposes the mount directory of every mounted volume),
 *  3. the app's external-files dirs (one per volume, the volume root is derived from them),
 *  4. the mount points listed under /storage (e.g. /storage/1A2B-3C4D), which some OEMs expose for OTG drives even
 *     when the first two sources do not report them.
 */
fun accessibleStorageRoots(context: Context): List<File> {
    val roots = linkedSetOf<String>()

    fun addRoot(file: File?) {
        if (file == null) return
        try {
            val canonical = file.canonicalFile
            if (canonical.exists() && canonical.isDirectory) {
                roots += canonical.absolutePath
            }
        } catch (_: Throwable) {
            if (file.exists() && file.isDirectory) roots += file.absolutePath
        }
    }

    addRoot(Environment.getExternalStorageDirectory())

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        try {
            val storageManager = context.getSystemService(StorageManager::class.java)
            storageManager?.storageVolumes?.forEach { volume ->
                val state = volume.state
                if (state == Environment.MEDIA_MOUNTED || state == Environment.MEDIA_MOUNTED_READ_ONLY) {
                    addRoot(volume.directory)
                }
            }
        } catch (_: Throwable) {
            // Keep the other sources below.
        }
    }

    // Works on every Android version: <volume root>/Android/data/<package>/files -> <volume root>.
    try {
        context.getExternalFilesDirs(null).forEach { appFilesDir ->
            if (appFilesDir == null) return@forEach
            val path = appFilesDir.absolutePath
            val androidIdx = path.indexOf("/Android/data")
            if (androidIdx > 0) {
                addRoot(File(path.substring(0, androidIdx)))
            } else {
                var current: File? = appFilesDir
                repeat(4) { current = current?.parentFile }
                addRoot(current)
            }
        }
    } catch (_: Throwable) {
        // Keep the other sources.
    }

    // Removable volumes are mounted as /storage/<UUID>; "emulated" is internal storage and "self" is an alias of it.
    try {
        File("/storage").listFiles()?.forEach { mount ->
            val name = mount.name
            if (name.equals("emulated", ignoreCase = true) || name.equals("self", ignoreCase = true)) return@forEach
            if (mount.isDirectory && mount.canRead()) addRoot(mount)
        }
    } catch (_: Throwable) {
        // /storage can be unreadable on some builds; the sources above already cover most phones.
    }

    return roots.map(::File)
}

/** True when [path] lives on a removable volume (/storage/<UUID>/...) whose mount point is currently not available. */
fun isOnUnavailableRemovableVolume(path: String): Boolean {
    if (!path.startsWith("/storage/")) return false
    val parts = path.removePrefix("/storage/").split('/')
    val volume = parts.firstOrNull().orEmpty()
    if (volume.isEmpty() || volume.equals("emulated", ignoreCase = true) || volume.equals("self", ignoreCase = true)) return false
    return try {
        !File("/storage/$volume").let { it.exists() && it.isDirectory }
    } catch (_: Throwable) {
        false
    }
}
