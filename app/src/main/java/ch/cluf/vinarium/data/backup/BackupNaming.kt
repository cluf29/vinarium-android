package ch.cluf.vinarium.data.backup

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/** Backup file naming: `vinarium-backup-YYYYMMDD-HHmm.zip`. */
object BackupNaming {
    private val FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd-HHmm")

    fun fileName(at: LocalDateTime = LocalDateTime.now()): String =
        "vinarium-backup-${FORMATTER.format(at)}.zip"
}
