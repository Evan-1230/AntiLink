package com.antigravity.remote.shell.data

import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

sealed interface DiskReadResult {
  data object Missing : DiskReadResult
  data class Ok(val content: String) : DiskReadResult
  data class Error(val cause: Throwable) : DiskReadResult
}

/**
 * Shared crash-safe atomic JSON file helper with per-path locking and corrupt-file backups.
 * Never overwrites an existing file after an unexpected read/decrypt error.
 */
object AtomicJsonStore {
  private val pathLocks = ConcurrentHashMap<String, Any>()

  fun <T> withFileLock(file: File, block: () -> T): T {
    val key = runCatching { file.canonicalPath }.getOrElse { file.absolutePath }
    val lock = pathLocks.computeIfAbsent(key) { Any() }
    return synchronized(lock) { block() }
  }

  fun readTextSafe(file: File): DiskReadResult = withFileLock(file) {
    if (!file.exists()) return@withFileLock DiskReadResult.Missing
    if (!file.isFile) return@withFileLock DiskReadResult.Error(IllegalStateException("Path is not a regular file: ${file.name}"))
    try {
      DiskReadResult.Ok(file.readText(StandardCharsets.UTF_8))
    } catch (t: Throwable) {
      DiskReadResult.Error(t)
    }
  }

  fun writeTextAtomic(file: File, content: String): Unit = withFileLock(file) {
    val parent = file.parentFile
    if (parent != null && !parent.exists()) {
      parent.mkdirs()
    }
    val tmp = File(parent ?: File("."), "${file.name}.${UUID.randomUUID().toString().take(12)}.tmp")
    val bytes = content.toByteArray(StandardCharsets.UTF_8)
    try {
      FileOutputStream(tmp).use { fos ->
        fos.write(bytes)
        fos.flush()
        runCatching { fos.fd.sync() }
      }
      val srcPath = tmp.toPath()
      val dstPath = file.toPath()
      try {
        Files.move(srcPath, dstPath, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
      } catch (_: Throwable) {
        try {
          Files.move(srcPath, dstPath, StandardCopyOption.REPLACE_EXISTING)
        } catch (_: Throwable) {
          if (!tmp.renameTo(file)) {
            FileOutputStream(file).use { fos ->
              fos.write(bytes)
              fos.flush()
              runCatching { fos.fd.sync() }
            }
          }
        }
      }
    } finally {
      if (tmp.exists()) {
        runCatching { tmp.delete() }
      }
    }
  }

  fun backupCorruptFile(file: File) = withFileLock(file) {
    try {
      if (!file.isFile) return@withFileLock
      val parent = file.parentFile ?: return@withFileLock
      val bak = File(parent, "${file.name}.corrupt.${System.currentTimeMillis()}.bak")
      file.copyTo(bak, overwrite = true)
      val prefix = "${file.name}.corrupt."
      val existingBaks = parent.listFiles { _, name -> name.startsWith(prefix) && name.endsWith(".bak") }
        ?.sortedByDescending { it.lastModified() }
        .orEmpty()
      existingBaks.drop(2).forEach { old -> runCatching { old.delete() } }
    } catch (_: Throwable) {
    }
  }
}
