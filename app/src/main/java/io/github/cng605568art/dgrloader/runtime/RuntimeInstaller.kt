package io.github.cng605568art.dgrloader.runtime

import android.os.SystemClock
import android.system.Os
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.tukaani.xz.XZInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.GZIPInputStream
import kotlin.coroutines.coroutineContext

sealed interface InstallState {
    data object NotInstalled : InstallState
    data class Installed(val runtime: InstalledRuntime) : InstallState
    data class Downloading(val downloadedBytes: Long, val totalBytes: Long) : InstallState {
        val fraction: Float? get() = if (totalBytes > 0) (downloadedBytes.toFloat() / totalBytes).coerceIn(0f, 1f) else null
    }
    data object Verifying : InstallState
    data class Extracting(val fraction: Float, val entry: String) : InstallState
    data class Failed(val message: String, val previous: InstalledRuntime?) : InstallState

    val isBusy: Boolean get() = this is Downloading || this is Verifying || this is Extracting
}

/**
 * Downloads a runtime package (.tar.xz / .tar.gz / .tar) from a configurable HTTPS URL with
 * resume support, optionally verifies its SHA-256, extracts it with permissions and symlinks
 * intact, validates manifest.json and atomically swaps it into place.
 */
class RuntimeInstaller(private val paths: RuntimePaths) {

    private val _state = MutableStateFlow(initialState())
    val state: StateFlow<InstallState> = _state.asStateFlow()
    private val mutex = Mutex()

    fun installed(): InstalledRuntime? = runCatching {
        if (paths.installedInfo.isFile) InstalledRuntime.fromJson(paths.installedInfo.readText()) else null
    }.getOrNull()

    private fun initialState(): InstallState = installed()?.let { InstallState.Installed(it) } ?: InstallState.NotInstalled

    fun refresh() {
        if (!_state.value.isBusy) _state.value = initialState()
    }

    suspend fun install(url: String, expectedSha256: String?) {
        mutex.withLock {
            withContext(Dispatchers.IO) { performInstall(url, expectedSha256) }
        }
    }

    private suspend fun performInstall(url: String, expectedSha256: String?) {
        val previous = installed()
        try {
            val cleanUrl = url.trim()
            require(cleanUrl.startsWith("https://")) { "The runtime URL must start with https://" }
            paths.ensureDirs()
            val archive = File(paths.downloads, "runtime-package.bin")
            val marker = File(paths.downloads, "runtime-package.url")
            if (!marker.isFile || marker.readText() != cleanUrl) {
                archive.delete()
                marker.writeText(cleanUrl)
            }

            _state.value = InstallState.Downloading(archive.length(), -1)
            download(cleanUrl, archive)

            val sha = expectedSha256?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
            if (sha != null) {
                _state.value = InstallState.Verifying
                val actual = sha256(archive)
                if (actual != sha) {
                    archive.delete()
                    throw IOException("SHA-256 mismatch.\nExpected $sha\nGot      $actual")
                }
            }

            FileOps.deleteTree(paths.staging)
            paths.staging.mkdirs()
            extract(archive, paths.staging)

            val packageRoot = locatePackageRoot(paths.staging)
            val manifest = RuntimeManifest.parse(File(packageRoot, RuntimeManifest.FILE_NAME).readText())
            require(manifest.arch.equals("arm64-v8a", true) || manifest.arch.equals("aarch64", true)) {
                "This package is built for ${manifest.arch}; only arm64-v8a packages are supported."
            }
            require(File(packageRoot, manifest.entrypoint).isFile) {
                "Entrypoint \"${manifest.entrypoint}\" is missing from the package."
            }

            FileOps.deleteTree(paths.runtime)
            Os.rename(packageRoot.path, paths.runtime.path)
            FileOps.deleteTree(paths.staging)

            val info = InstalledRuntime(manifest, cleanUrl, System.currentTimeMillis())
            paths.installedInfo.writeText(info.toJson())
            archive.delete()
            marker.delete()
            _state.value = InstallState.Installed(info)
        } catch (e: CancellationException) {
            FileOps.deleteTree(paths.staging)
            _state.value = previous?.let { InstallState.Installed(it) } ?: InstallState.NotInstalled
            throw e
        } catch (e: TarExtractor.InterruptedIOException) {
            FileOps.deleteTree(paths.staging)
            _state.value = previous?.let { InstallState.Installed(it) } ?: InstallState.NotInstalled
            throw CancellationException("Runtime installation cancelled")
        } catch (e: Exception) {
            FileOps.deleteTree(paths.staging)
            _state.value = InstallState.Failed(e.message ?: e.javaClass.simpleName, installed())
        }
    }

    suspend fun uninstall() {
        mutex.withLock {
            withContext(Dispatchers.IO) {
                FileOps.deleteTree(paths.runtime)
                FileOps.deleteTree(paths.staging)
                FileOps.deleteTree(paths.downloads)
                _state.value = InstallState.NotInstalled
            }
        }
    }

    private suspend fun download(url: String, target: File) {
        var existing = if (target.isFile) target.length() else 0L
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 60_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "DGR-Mobile-Loader")
            setRequestProperty("Accept", "application/octet-stream")
            if (existing > 0) setRequestProperty("Range", "bytes=$existing-")
        }
        try {
            val append = when (val code = connection.responseCode) {
                HttpURLConnection.HTTP_PARTIAL -> true
                HttpURLConnection.HTTP_OK -> {
                    existing = 0
                    false
                }
                416 -> if (existing > 0) return else throw IOException("Server rejected the download (HTTP 416)")
                404 -> throw IOException("Runtime package not found (HTTP 404). Publish one or set another URL in Settings.")
                else -> throw IOException("Download failed: HTTP $code ${connection.responseMessage.orEmpty()}")
            }
            val length = connection.contentLengthLong
            val total = if (length >= 0) existing + length else -1L
            var downloaded = existing
            var lastUpdate = 0L
            connection.inputStream.use { input ->
                FileOutputStream(target, append).use { out ->
                    val buffer = ByteArray(128 * 1024)
                    while (true) {
                        coroutineContext.ensureActive()
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        downloaded += n
                        val now = SystemClock.uptimeMillis()
                        if (now - lastUpdate > 150) {
                            lastUpdate = now
                            _state.value = InstallState.Downloading(downloaded, total)
                        }
                    }
                }
            }
            _state.value = InstallState.Downloading(downloaded, total)
            if (total > 0 && target.length() != total) throw IOException("Download incomplete — try again to resume.")
        } finally {
            connection.disconnect()
        }
    }

    private suspend fun extract(archive: File, destination: File) {
        val totalBytes = archive.length().coerceAtLeast(1)
        val context = coroutineContext
        CountingInputStream(FileInputStream(archive)).use { counting ->
            val buffered = BufferedInputStream(counting, 256 * 1024)
            val decompressed: InputStream = openDecompressed(buffered)
            var lastUpdate = 0L
            TarExtractor(destination).extract(
                input = decompressed,
                isCancelled = { !context.isActive },
                onEntry = { entry ->
                    val now = SystemClock.uptimeMillis()
                    if (now - lastUpdate > 120) {
                        lastUpdate = now
                        _state.value = InstallState.Extracting((counting.count.toFloat() / totalBytes).coerceIn(0f, 1f), entry)
                    }
                },
            )
            _state.value = InstallState.Extracting(1f, "")
        }
    }

    private fun openDecompressed(input: BufferedInputStream): InputStream {
        input.mark(8)
        val magic = ByteArray(6)
        var read = 0
        while (read < magic.size) {
            val n = input.read(magic, read, magic.size - read)
            if (n < 0) break
            read += n
        }
        input.reset()
        return when {
            read >= 6 && magic[0] == 0xFD.toByte() && magic[1] == '7'.code.toByte() && magic[2] == 'z'.code.toByte() &&
                magic[3] == 'X'.code.toByte() && magic[4] == 'Z'.code.toByte() && magic[5] == 0.toByte() ->
                XZInputStream(input, -1)
            read >= 2 && magic[0] == 0x1F.toByte() && magic[1] == 0x8B.toByte() -> GZIPInputStream(input, 64 * 1024)
            read >= 4 && magic[0] == 0x28.toByte() && magic[1] == 0xB5.toByte() && magic[2] == 0x2F.toByte() && magic[3] == 0xFD.toByte() ->
                throw IOException("Zstandard packages are not supported. Re-pack the runtime as .tar.xz or .tar.gz.")
            else -> input // plain .tar
        }
    }

    private fun locatePackageRoot(staging: File): File {
        if (File(staging, RuntimeManifest.FILE_NAME).isFile) return staging
        val children = staging.listFiles().orEmpty().filter { !it.name.startsWith(".") }
        val single = children.singleOrNull()
        if (single != null && single.isDirectory && !FileOps.isSymlink(single) && File(single, RuntimeManifest.FILE_NAME).isFile) {
            return single
        }
        throw IOException("manifest.json was not found at the root of the package.")
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(256 * 1024)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private class CountingInputStream(input: InputStream) : FilterInputStream(input) {
        @Volatile
        var count: Long = 0
            private set

        override fun read(): Int {
            val b = super.read()
            if (b >= 0) count++
            return b
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            val n = super.read(b, off, len)
            if (n > 0) count += n
            return n
        }

        override fun skip(n: Long): Long {
            val skipped = super.skip(n)
            count += skipped
            return skipped
        }
    }
}
