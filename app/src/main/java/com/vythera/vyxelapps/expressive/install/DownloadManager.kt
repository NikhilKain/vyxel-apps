package com.vythera.vyxelapps.expressive.install

import android.content.Context
import com.vythera.vyxelapps.expressive.data.model.AppItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.io.File

/** Lifecycle of one app's download + install. */
sealed interface DownloadState {
    data object Idle : DownloadState
    data object Connecting : DownloadState
    data class Downloading(
        val progress: Float,
        val bytesRead: Long,
        val totalBytes: Long,
    ) : DownloadState
    data class Ready(val file: File) : DownloadState
    data object Installing : DownloadState
    data object Installed : DownloadState
    data class Failed(val message: String) : DownloadState
}

/**
 * Per-item download state for the Expressive UI.
 *
 * The transfer itself is [FastDownloader], shared with Classic so both shells download
 * at the same speed. This class is only the bookkeeping: state is keyed by
 * [AppItem.id] so the same button can be rendered anywhere in the UI — rail card,
 * detail screen, updates list — and stay in sync.
 */
class DownloadManager(private val context: Context) {

    private val ledger=TransferLedger()
    val states: StateFlow<Map<String, DownloadState>> = ledger.states
    val items: StateFlow<Map<String,AppItem>> = ledger.items
    val dismissed: StateFlow<Set<String>> = ledger.dismissed

    /** Session labels only. Do not retain large descriptions, screenshots or readmes. */
    fun track(item: AppItem) = ledger.track(item)

    /** Dismiss results only; never erase files or interrupt active transfers. */
    fun dismissFinished() = ledger.dismissFinished()

    // Recreated on every use: "Clear cache" in Android settings removes the folder
    // while the app keeps running, and every download after that failed to open its file.
    private val downloadDir: File get() = File(context.cacheDir, "downloads").apply { mkdirs() }


    // `update` rather than an assignment on `value`: progress arrives from one
    // coroutine per download, and a read-modify-write lets concurrent downloads drop
    // each other's updates — a second download would freeze the first one's bar.
    fun setState(id: String, state: DownloadState) {
        ledger.setState(id,state)
    }


    fun clear(id: String) {
        ledger.clear(id)
    }

    /**
     * Downloads an app's base APK and every split it comes with.
     *
     * All of them or none: a split install is committed as one session, so a bundle
     * missing one part is not a partially working app, it is a session the package
     * manager rejects. Progress is reported against the total of all parts, so the
     * bar reflects what is actually left rather than restarting per file.
     */
    suspend fun downloadAll(item: AppItem): Result<List<File>> {
        track(item)
        val base = item.downloadUrl
            ?: return Result.failure(IllegalStateException("No download URL"))
        val urls = listOf(base) + item.splitUrls
        if (urls.size == 1) return download(item).map { listOf(it) }

        setState(item.id, DownloadState.Connecting)

        return withContext(Dispatchers.IO) {
            runCatching {
                val stem = item.packageName ?: item.id.hashCode().toString()
                // The per-part sizes are not known up front — only the base APK's is
                // reported — so progress is counted in parts completed plus the
                // fraction of the part in flight. It is honest about what remains
                // without pretending to a byte count nobody sent.
                val files = urls.mapIndexed { index, url ->
                    val target = File(downloadDir, if (index == 0) "$stem.apk" else "$stem.split$index.apk")
                    FastDownloader.download(url, target, 0L) { done, total ->
                        val within = if (total > 0) done.toFloat() / total else 0f
                        setState(
                            item.id,
                            DownloadState.Downloading(
                                progress = (index + within) / urls.size,
                                bytesRead = done,
                                totalBytes = total,
                            ),
                        )
                    }
                    target
                }
                setState(item.id, DownloadState.Ready(files.first()))
                files
            }.onFailure { error ->
                setState(item.id, DownloadState.Failed(error.message ?: "Download failed"))
            }
        }
    }

    suspend fun download(item: AppItem): Result<File> {
        track(item)
        val url = item.downloadUrl
            ?: return Result.failure(IllegalStateException("No download URL"))

        setState(item.id, DownloadState.Connecting)

        return withContext(Dispatchers.IO) {
            runCatching {
                val target = File(downloadDir, "${item.packageName ?: item.id.hashCode()}.apk")
                FastDownloader.download(url, target, item.sizeBytes) { done, total ->
                    setState(
                        item.id,
                        DownloadState.Downloading(
                            progress = if (total > 0) done.toFloat() / total else -1f,
                            bytesRead = done,
                            totalBytes = total,
                        ),
                    )
                }
                setState(item.id, DownloadState.Ready(target))
                target
            }.onFailure { error ->
                setState(item.id, DownloadState.Failed(error.message ?: "Download failed"))
            }
        }
    }

    /** Drops cached APKs; called from Settings. */
    fun clearCache(): Long {
        var freed = 0L
        downloadDir.listFiles()?.forEach {
            freed += it.length()
            it.delete()
        }
        return freed
    }

    fun cacheSize(): Long = downloadDir.listFiles()?.sumOf { it.length() } ?: 0L
}
