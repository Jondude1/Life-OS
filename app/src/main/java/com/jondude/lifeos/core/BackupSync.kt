package com.jondude.lifeos.core

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.jondude.lifeos.BuildConfig
import com.jondude.lifeos.brain.Nexus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

/** Moves backups between the phone, the vault on Nexus and files Jon shares or picks. */
object BackupSync {
    data class Found(val label: String, val path: String, val backup: JSONObject)

    /** Writes today's copy to the vault. Null when there's no vault; false when the phone has too little to be worth it. */
    suspend fun toVault(ctx: Context): Boolean? = withContext(Dispatchers.IO) {
        if (!Nexus.vaultConfigured) return@withContext null
        val b = Backup.snapshot(ctx.filesDir, BuildConfig.VERSION_CODE)
        // A fresh install has almost nothing; never let it write over a good copy.
        if (Backup.total(b) < 5) return@withContext false
        try {
            val md = Backup.toMarkdown(b)
            Nexus.putFile(Backup.VAULT_PATH, md)
            Nexus.putFile(Backup.weeklyPath(Logic.weekId(System.currentTimeMillis())), md)
            Prefs.sp.edit().putLong("lastBackup", System.currentTimeMillis()).apply()
            true
        } catch (_: Exception) { false }
    }

    /** The newest copy plus the weekly copies from the last two months, newest first. */
    suspend fun inVault(): List<Found> = withContext(Dispatchers.IO) {
        val week = 7 * 24 * 60 * 60 * 1000L
        val now = System.currentTimeMillis()
        val paths = listOf("Latest" to Backup.VAULT_PATH) + (0 until 9).map { i ->
            val w = Logic.weekId(now - i * week); "Week ${w.substringAfter("-W")}" to Backup.weeklyPath(w)
        }
        paths.distinctBy { it.second }.mapNotNull { (label, path) ->
            try { Found(label, path, Backup.fromText(Nexus.getFile(path))) } catch (_: Exception) { null }
        }
    }

    fun restore(ctx: Context, b: JSONObject) {
        Backup.restore(ctx.filesDir, b)
        Store.init(ctx)
    }

    /** Opens the share sheet with a backup file (save it to Drive, Files or send it to yourself). */
    fun share(ctx: Context) {
        val dir = File(ctx.cacheDir, "backup").apply { mkdirs() }
        val f = File(dir, "lifeos-backup-${Store.today()}.json")
        f.writeText(Backup.snapshot(ctx.filesDir, BuildConfig.VERSION_CODE).toString())
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".updates", f)
        val send = Intent(Intent.ACTION_SEND).setType("application/json").putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_SUBJECT, "Life OS backup ${Store.today()}").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        ctx.startActivity(Intent.createChooser(send, "Save the backup").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
