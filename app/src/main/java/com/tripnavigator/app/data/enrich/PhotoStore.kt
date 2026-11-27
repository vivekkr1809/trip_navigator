package com.tripnavigator.app.data.enrich

import java.io.File
import java.security.MessageDigest

/** Photo files live under filesDir/photos/<hash of place key>/, referenced by relative path. */
class PhotoStore(private val filesDir: File) {
    fun dirFor(placeKey: String): String = "photos/" + sha1(placeKey).take(16)

    fun write(relativePath: String, bytes: ByteArray) {
        val file = resolve(relativePath)
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(file)) {
            file.delete()
            tmp.renameTo(file)
        }
    }

    fun resolve(relativePath: String) = File(filesDir, relativePath)

    fun deleteDir(placeKey: String) {
        File(filesDir, dirFor(placeKey)).deleteRecursively()
    }

    fun delete(relativePath: String) {
        resolve(relativePath).delete()
    }

    fun deleteAll() {
        File(filesDir, "photos").deleteRecursively()
    }

    private fun sha1(s: String) = MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
}
