package com.neartok.app.core.util

import java.io.File
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

fun String.sha256(): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(toByteArray(Charsets.UTF_8))
    return digest.joinToString("") { "%02x".format(it) }
}

fun compareVersions(a: String, b: String): Int {
    val left = a.trim().removePrefix("v").split('.', '-', '+')
    val right = b.trim().removePrefix("v").split('.', '-', '+')
    val size = maxOf(left.size, right.size)
    for (i in 0 until size) {
        val l = left.getOrNull(i)?.toIntOrNull() ?: 0
        val r = right.getOrNull(i)?.toIntOrNull() ?: 0
        if (l != r) return l.compareTo(r)
    }
    return 0
}

fun Long.formatCount(): String = when {
    this >= 1_000_000_000L -> String.format(Locale.US, "%.1fB", this / 1_000_000_000.0)
    this >= 1_000_000L -> String.format(Locale.US, "%.1fM", this / 1_000_000.0)
    this >= 1_000L -> String.format(Locale.US, "%.1fK", this / 1_000.0)
    else -> toString()
}

fun Long.formatDuration(): String {
    val totalSeconds = (this / 1000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    else String.format(Locale.US, "%d:%02d", minutes, seconds)
}

/** TikTok отдаёт время в секундах. */
fun Long.formatDate(): String {
    if (this <= 0L) return "—"
    val millis = if (this < 10_000_000_000L) this * 1000L else this
    return SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(Date(millis))
}

fun Long.formatBytes(): String = when {
    this >= 1024L * 1024L * 1024L -> String.format(Locale.US, "%.2f ГБ", this / (1024.0 * 1024 * 1024))
    this >= 1024L * 1024L -> String.format(Locale.US, "%.1f МБ", this / (1024.0 * 1024))
    this >= 1024L -> String.format(Locale.US, "%.0f КБ", this / 1024.0)
    else -> "$this Б"
}

fun isSafeZipEntry(name: String): Boolean {
    if (name.isBlank()) return false
    if (name.startsWith("/") || name.startsWith("\\")) return false
    if (name.contains("..")) return false
    if (name.contains('\\')) return false
    if (name.length > 240) return false
    return true
}

fun safeResolve(root: File, entryName: String): File {
    require(isSafeZipEntry(entryName)) { "Небезопасный путь в архиве: $entryName" }
    val target = File(root, entryName)
    val rootPath = root.canonicalFile.path + File.separator
    require(target.canonicalPath.startsWith(rootPath)) { "Выход за пределы каталога: $entryName" }
    return target
}

/** "#RRGGBB", "#AARRGGBB" или "RRGGBB" -> ARGB Long. */
fun parseArgbColor(raw: String?): Long? {
    if (raw.isNullOrBlank()) return null
    var value = raw.trim().removePrefix("#")
    if (value.length == 6) value = "FF$value"
    if (value.length != 8) return null
    return value.toLongOrNull(16) ?: return null
}

fun Long.percentOf(total: Long): Float =
    if (total <= 0L) 0f else (this.toDouble() / total).coerceIn(0.0, 1.0).toFloat()

fun Long.timeAgo(): String {
    val diff = abs(System.currentTimeMillis() - (if (this < 10_000_000_000L) this * 1000 else this))
    val minutes = diff / 60_000
    return when {
        minutes < 1 -> "только что"
        minutes < 60 -> "$minutes мин"
        minutes < 24 * 60 -> "${minutes / 60} ч"
        minutes < 30 * 24 * 60 -> "${minutes / (24 * 60)} дн"
        else -> SimpleDateFormat("dd.MM.yy", Locale.getDefault()).format(Date(if (this < 10_000_000_000L) this * 1000 else this))
    }
}
