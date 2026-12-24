package com.crisp.status

import java.io.File

/**
 * Lumi's own copies of picked videos. Each pick gets its own folder, so opening a new video never touches
 * the one that's already there, and a pick that fails leaves nothing behind.
 * [root] must not be a cache folder: Android empties those on its own when the phone runs low on space.
 */
class Inbox(private val root: File) {
  /** Gives [fill] an empty place for the new copy. If it fails, only that new copy is removed. */
  @Synchronized fun <T> add(fill: (File) -> T): T {
    var n = System.currentTimeMillis()
    while (File(root, "$n").exists()) n++
    val dir = File(root, "$n").apply { mkdirs() }
    try { return fill(File(dir, "video.mp4")) } catch (e: Throwable) { dir.deleteRecursively(); throw e }
  }

  /** Removes a copy and everything made from it. */
  fun drop(copy: File?) { copy?.parentFile?.takeIf { it.parentFile == root }?.deleteRecursively() }

  /** Nothing is picked when Lumi starts, so whatever is still here is left over. */
  fun clear() { root.deleteRecursively() }
}
