package com.example.backup

import android.content.Context
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.os.PowerManager
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import com.example.data.ActiveBackupProgress
import com.example.data.BackupSettings
import com.example.data.ConnectionTestResult
import com.example.data.db.BackupRepository
import com.example.data.db.BackupRunEntity
import com.example.data.db.SourceFolderEntity
import com.example.data.db.SyncedFileEntity
import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.msfscc.FileAttributes
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.SmbConfig
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.share.DiskShare
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.ConnectException
import java.net.InetSocketAddress
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.ArrayDeque
import java.util.Calendar
import java.util.EnumSet
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import javax.net.SocketFactory

private data class LocalFileCandidate(
    val folderId: Long,
    val uri: Uri,
    val name: String,
    val mimeType: String?,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
    val relativeSubdir: String
)

class SmbBackupEngine(
    private val context: Context,
    private val repository: BackupRepository
) {

    private fun buildConfig(requireSigning: Boolean, useLanSocketFactory: Boolean): SmbConfig {
        val baseFactory = if (useLanSocketFactory) {
            NetworkScanner.getLanSocketFactory(context) ?: SocketFactory.getDefault()
        } else {
            SocketFactory.getDefault()
        }
        return SmbConfig.builder()
            .withTimeout(30, TimeUnit.SECONDS)
            .withWriteTimeout(60, TimeUnit.SECONDS)
            .withReadTimeout(60, TimeUnit.SECONDS)
            .withSoTimeout(60, TimeUnit.SECONDS)
            .withNegotiatedBufferSize()
            .withSigningRequired(requireSigning)
            .withSocketFactory(NetworkScanner.tunedSocketFactory(baseFactory))
            .build()
    }

    private fun buildAuth(settings: BackupSettings): AuthenticationContext {
        return if (settings.username.isBlank()) {
            AuthenticationContext.guest()
        } else {
            AuthenticationContext(
                settings.username.trim(),
                settings.password.toCharArray(),
                settings.domain.trim().ifBlank { null }
            )
        }
    }

    suspend fun testConnection(settings: BackupSettings): ConnectionTestResult = withContext(Dispatchers.IO) {
        if (settings.pcHost.isBlank()) {
            return@withContext ConnectionTestResult.Error(
                message = "Vyplňte IP adresu nebo název PC.",
                hint = "Zjistíte ji ve Windows 11 příkazem ipconfig."
            )
        }
        if (settings.sanitizedShareName.isBlank()) {
            return@withContext ConnectionTestResult.Error(
                message = "Vyplňte název sdílené složky.",
                hint = "Například ZalohyTelefonu."
            )
        }

        val host = settings.pcHost.trim()
        val localIp = NetworkScanner.getLocalIpv4(context)
        if (!NetworkScanner.hasLocalNetworkPermission(context)) {
            return@withContext ConnectionTestResult.Error(
                message = "Chybí oprávnění „Přístup k lokální síti“ (Android 17).",
                hint = "Klepněte na tlačítko Povolit přístup k domácí síti a poté zkuste spojení znovu."
            )
        }
        if (NetworkScanner.isEmulatorNatIp(localIp) && (host.startsWith("192.168.") || host.startsWith("10."))) {
            return@withContext ConnectionTestResult.Error(
                message = "Aplikace běží v emulátoru ($localIp), který nemá přístup do vaší domácí sítě.",
                hint = "Pro reálné připojení k $host:${settings.port} nainstalujte APK přímo do telefonu připojeného k domácí síti."
            )
        }

        val canSign = settings.requireSmbSigning && settings.username.isNotBlank()
        val lanAttempt = runCatching { executeConnectionTest(settings, host, canSign, useLanSocketFactory = true) }
        val finalResult = if (lanAttempt.isSuccess) {
            lanAttempt.getOrThrow()
        } else {
            val firstEx = lanAttempt.exceptionOrNull()
            val retryDefault = if (NetworkScanner.getLanSocketFactory(context) != null &&
                (firstEx is ConnectException || firstEx is SocketTimeoutException || firstEx is IOException)
            ) {
                runCatching { executeConnectionTest(settings, host, canSign, useLanSocketFactory = false) }
            } else {
                null
            }
            if (retryDefault != null && retryDefault.isSuccess) {
                retryDefault.getOrThrow()
            } else {
                val ex = retryDefault?.exceptionOrNull() ?: firstEx ?: IOException("Neznámá chyba")
                mapSmbError(ex, host, settings.port, localIp)
            }
        }
        finalResult
    }

    private fun executeConnectionTest(
        settings: BackupSettings,
        host: String,
        canSign: Boolean,
        useLanSocketFactory: Boolean
    ): ConnectionTestResult.Success {
        SMBClient(buildConfig(canSign, useLanSocketFactory)).use { client ->
            client.connect(host, settings.port).use { connection ->
                connection.authenticate(buildAuth(settings)).use { session ->
                    (session.connectShare(settings.sanitizedShareName) as DiskShare).use { share ->
                        val deviceDir = settings.sanitizedDeviceFolder
                        ensureDirectoryRecursive(share, deviceDir)

                        // Verify write permissions by creating and deleting a tiny probe file
                        val probePath = "$deviceDir\\.pc_zaloha_test.tmp"
                        share.openFile(
                            probePath,
                            EnumSet.of(AccessMask.GENERIC_WRITE),
                            EnumSet.of(FileAttributes.FILE_ATTRIBUTE_HIDDEN),
                            SMB2ShareAccess.ALL,
                            SMB2CreateDisposition.FILE_OVERWRITE_IF,
                            null
                        ).use { file ->
                            val bytes = "OK".toByteArray(Charsets.UTF_8)
                            file.write(bytes, 0, 0, bytes.size)
                        }
                        runCatching { share.rm(probePath) }

                        val targetPath = "\\\\$host\\${settings.sanitizedShareName}\\$deviceDir"
                        return ConnectionTestResult.Success(
                            message = "Spojení i zápis do složky fungují správně.",
                            targetPath = targetPath
                        )
                    }
                }
            }
        }
    }

    suspend fun countFilesInFolder(treeUriString: String): Int = withContext(Dispatchers.IO) {
        runCatching {
            val treeUri = Uri.parse(treeUriString)
            val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val fast = countRecursiveFast(treeUri, rootDocId, 0, maxEntries = 5000)
            if (fast >= 0) return@withContext fast
            val root = DocumentFile.fromTreeUri(context, treeUri) ?: return@withContext 0
            countRecursiveFallback(root, 0, maxEntries = 5000)
        }.getOrDefault(0)
    }

    private fun countRecursiveFast(treeUri: Uri, parentDocId: String, current: Int, maxEntries: Int): Int {
        var count = current
        if (count >= maxEntries) return count
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        )
        val cursor = runCatching {
            context.contentResolver.query(childrenUri, projection, null, null, null)
        }.getOrNull() ?: return -1

        val subDirs = mutableListOf<String>()
        cursor.use { c ->
            val idIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
            while (c.moveToNext() && count < maxEntries) {
                val name = if (nameIdx >= 0) c.getString(nameIdx) else null
                if (name.isNullOrEmpty() || name.startsWith(".")) continue
                val mime = if (mimeIdx >= 0) c.getString(mimeIdx) else null
                val docId = if (idIdx >= 0) c.getString(idIdx) else null
                if (mime == DocumentsContract.Document.MIME_TYPE_DIR && !docId.isNullOrEmpty()) {
                    subDirs.add(docId)
                } else {
                    count++
                }
            }
        }
        for (subId in subDirs) {
            if (count >= maxEntries) break
            val next = countRecursiveFast(treeUri, subId, count, maxEntries)
            if (next < 0) return -1
            count = next
        }
        return count
    }

    private fun countRecursiveFallback(dir: DocumentFile, current: Int, maxEntries: Int): Int {
        var count = current
        if (count >= maxEntries) return count
        for (child in dir.listFiles()) {
            if (child.isDirectory) {
                count = countRecursiveFallback(child, count, maxEntries)
            } else if (child.isFile) {
                count++
            }
            if (count >= maxEntries) break
        }
        return count
    }

    suspend fun runBackup(
        settings: BackupSettings,
        triggerType: String,
        onProgress: (ActiveBackupProgress) -> Unit
    ): BackupRunEntity = withContext(Dispatchers.IO) {
        val startedAt = System.currentTimeMillis()
        val targetBase = "\\\\${settings.pcHost.trim()}\\${settings.sanitizedShareName}\\${settings.sanitizedDeviceFolder}"

        if (!settings.isPcConfigured) {
            return@withContext recordFailure(startedAt, triggerType, targetBase, "PC není nastaveno. Vyplňte IP adresu a název sdílené složky.")
        }

        if (settings.wifiOnly && !NetworkScanner.isOnWifi(context)) {
            return@withContext recordFailure(startedAt, triggerType, targetBase, "Zařízení není připojeno k domácí síti (Wi-Fi ani Ethernet LAN).")
        }

        val folders = repository.getEnabledFolders()
        if (folders.isEmpty()) {
            return@withContext recordFailure(startedAt, triggerType, targetBase, "Nejsou vybrány žádné zdrojové složky k záloze.")
        }

        if (settings.enabledCategories.isEmpty()) {
            return@withContext recordFailure(startedAt, triggerType, targetBase, "V záložce Soubory vyberte alespoň jeden typ souborů.")
        }

        onProgress(ActiveBackupProgress(isRunning = true, phaseText = "Skenuji vybrané složky…"))

        val candidates = mutableListOf<LocalFileCandidate>()
        for (folder in folders) {
            currentCoroutineContext().ensureActive()
            val found = scanFolderCandidates(folder)
            repository.updateFolderStats(folder.id, found.size)
            candidates.addAll(found)
        }

        val matching = candidates.filter { candidate ->
            val category = FileClassifier.classify(candidate.name, candidate.mimeType)
            category.id in settings.enabledCategories
        }

        if (matching.isEmpty()) {
            val done = BackupRunEntity(
                startedAt = startedAt,
                finishedAt = System.currentTimeMillis(),
                triggerType = triggerType,
                status = "SUCCESS",
                uploadedCount = 0,
                skippedCount = 0,
                failedCount = 0,
                bytesTransferred = 0L,
                targetPath = targetBase,
                message = "Nenalezeny žádné soubory odpovídající zvoleným kategoriím."
            )
            repository.recordRun(done)
            return@withContext done
        }

        // Pre-filter already synced files so percentage and ETA reflect actual bytes to transfer
        onProgress(ActiveBackupProgress(isRunning = true, phaseText = "Kontroluji nové soubory…", totalCount = matching.size))
        val pending = mutableListOf<LocalFileCandidate>()
        var skipped = 0
        for (file in matching) {
            currentCoroutineContext().ensureActive()
            val fileKey = "${file.folderId}|${file.relativeSubdir}|${file.name}"
            if (repository.isAlreadySynced(fileKey, file.sizeBytes, file.lastModifiedMs)) {
                skipped++
            } else {
                pending.add(file)
            }
        }

        if (pending.isEmpty()) {
            val done = BackupRunEntity(
                startedAt = startedAt,
                finishedAt = System.currentTimeMillis(),
                triggerType = triggerType,
                status = "SUCCESS",
                uploadedCount = 0,
                skippedCount = skipped,
                failedCount = 0,
                bytesTransferred = 0L,
                targetPath = targetBase,
                message = "Vše je aktuální (zkontrolováno $skipped souborů, nic nového)."
            )
            repository.recordRun(done)
            return@withContext done
        }

        val totalBytesToUpload = pending.sumOf { it.sizeBytes.coerceAtLeast(0L) }
        var uploaded = 0
        var failed = 0
        var bytesTransferred = 0L
        var lastErrorMsg = ""
        val uploadClockStartMs = System.currentTimeMillis()
        var lastProgressEmitMs = 0L
        var smoothedSpeedBps = 0L
        var lastSpeedSampleMs = uploadClockStartMs
        var lastSpeedSampleBytes = 0L
        val uploadedKeys = mutableSetOf<String>()

        val canSign = settings.requireSmbSigning && settings.username.isNotBlank()

        if (!NetworkScanner.hasLocalNetworkPermission(context)) {
            return@withContext recordFailure(
                startedAt,
                triggerType,
                targetBase,
                "Chybí oprávnění Přístup k lokální síti (Android 17). Povolte ho v záložce Plán a PC."
            )
        }

        // Hold temporary CPU + high-performance Wi-Fi locks strictly during the active transfer
        val powerManager = context.applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val wakeLock = runCatching {
            powerManager?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "PCZaloha:ActiveTransfer")?.apply {
                setReferenceCounted(false)
                acquire(2 * 60 * 60 * 1000L)
            }
        }.getOrNull()

        val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        @Suppress("DEPRECATION")
        val wifiLockMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            WifiManager.WIFI_MODE_FULL_LOW_LATENCY
        } else {
            WifiManager.WIFI_MODE_FULL_HIGH_PERF
        }
        val wifiLock = runCatching {
            wifiManager?.createWifiLock(wifiLockMode, "PCZaloha:WifiTransfer")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        }.getOrNull()

        try {
            onProgress(
                ActiveBackupProgress(
                    isRunning = true,
                    phaseText = "Připojuji se k Windows 11 PC…",
                    totalCount = pending.size,
                    skippedCount = skipped,
                    totalBytesToUpload = totalBytesToUpload,
                    percent = 0
                )
            )

            var reconnectAttempt = 0
            val maxReconnects = 3
            val host = settings.pcHost.trim()

            while (true) {
                currentCoroutineContext().ensureActive()
                val useLanFactory = runCatching {
                    val lanFactory = NetworkScanner.getLanSocketFactory(context) ?: return@runCatching false
                    lanFactory.createSocket().use { s ->
                        s.connect(InetSocketAddress(host, settings.port), 2200)
                    }
                    true
                }.getOrDefault(false)

                var sessionError: Throwable? = null
                try {
                    SMBClient(buildConfig(canSign, useLanFactory)).use { client ->
                        client.connect(host, settings.port).use { connection ->
                            connection.authenticate(buildAuth(settings)).use { session ->
                                (session.connectShare(settings.sanitizedShareName) as DiskShare).use { share ->
                                    val ensuredDirs = mutableSetOf<String>()
                                    val deviceRoot = settings.sanitizedDeviceFolder
                                    ensureDirectoryRecursive(share, deviceRoot, ensuredDirs)
                                    val chunkSize = connection.negotiatedProtocol.maxWriteSize.coerceIn(64 * 1024, 1024 * 1024)

                                    pending.forEachIndexed { index, file ->
                                        currentCoroutineContext().ensureActive()
                                        val fileKey = "${file.folderId}|${file.relativeSubdir}|${file.name}"
                                        if (fileKey in uploadedKeys) return@forEachIndexed

                                        val category = FileClassifier.classify(file.name, file.mimeType)

                                        val dirPath = buildRemoteDirectory(
                                            deviceRoot = deviceRoot,
                                            categoryFolder = category.folderName,
                                            relativeSubdir = file.relativeSubdir,
                                            lastModifiedMs = file.lastModifiedMs,
                                            sortByYearMonth = settings.sortByYearMonth,
                                            preserveSubfolders = settings.preserveSubfolders
                                        )
                                        if (dirPath !in ensuredDirs) {
                                            ensureDirectoryRecursive(share, dirPath, ensuredDirs)
                                        }

                                        val safeFileName = BackupSettings.sanitizeWindowsSegment(
                                            file.name.substringBeforeLast('.')
                                        ).ifBlank { "soubor" } +
                                            file.name.substringAfterLast('.', "").let { if (it.isNotEmpty()) ".$it" else "" }
                                        val remotePath = "$dirPath\\$safeFileName"

                                        fun emitProgressSnapshot(currentUploadedBytes: Long, force: Boolean) {
                                            val now = System.currentTimeMillis()
                                            if (!force && (now - lastProgressEmitMs) < 250L) return
                                            lastProgressEmitMs = now

                                            val windowMs = now - lastSpeedSampleMs
                                            if (windowMs >= 750L && currentUploadedBytes >= lastSpeedSampleBytes) {
                                                val deltaBytes = currentUploadedBytes - lastSpeedSampleBytes
                                                val instantBps = (deltaBytes * 1000L) / windowMs.coerceAtLeast(1L)
                                                smoothedSpeedBps = if (smoothedSpeedBps <= 0L) {
                                                    instantBps
                                                } else {
                                                    ((smoothedSpeedBps * 65L) + (instantBps * 35L)) / 100L
                                                }
                                                lastSpeedSampleMs = now
                                                lastSpeedSampleBytes = currentUploadedBytes
                                            }
                                            val elapsedMs = (now - uploadClockStartMs).coerceAtLeast(1L)
                                            val speedBps = if (smoothedSpeedBps > 0L) {
                                                smoothedSpeedBps
                                            } else if (elapsedMs >= 500L && currentUploadedBytes > 0L) {
                                                (currentUploadedBytes * 1000L) / elapsedMs
                                            } else {
                                                0L
                                            }
                                            val percent = if (totalBytesToUpload > 0L) {
                                                ((currentUploadedBytes * 100L) / totalBytesToUpload).toInt().coerceIn(0, 100)
                                            } else {
                                                (((index) * 100) / pending.size.coerceAtLeast(1)).coerceIn(0, 100)
                                            }
                                            val remainingBytes = (totalBytesToUpload - currentUploadedBytes).coerceAtLeast(0L)
                                            val etaSec = if (speedBps > 0L) {
                                                (remainingBytes + speedBps - 1L) / speedBps
                                            } else {
                                                null
                                            }
                                            onProgress(
                                                ActiveBackupProgress(
                                                    isRunning = true,
                                                    phaseText = "Zálohuji ${category.labelCs.lowercase()}…",
                                                    currentFileName = file.name,
                                                    processedCount = uploadedKeys.size + 1,
                                                    totalCount = pending.size,
                                                    uploadedCount = uploaded,
                                                    skippedCount = skipped,
                                                    bytesTransferred = currentUploadedBytes,
                                                    totalBytesToUpload = totalBytesToUpload,
                                                    percent = percent,
                                                    speedBytesPerSec = speedBps,
                                                    etaSeconds = etaSec
                                                )
                                            )
                                        }

                                        emitProgressSnapshot(bytesTransferred, force = true)

                                        try {
                                            val baseBytes = bytesTransferred
                                            val copied = uploadFileToSharePipelined(
                                                share = share,
                                                uri = file.uri,
                                                remotePath = remotePath,
                                                chunkSize = chunkSize
                                            ) { fileBytes ->
                                                emitProgressSnapshot(baseBytes + fileBytes, force = false)
                                            }
                                            uploaded++
                                            uploadedKeys.add(fileKey)
                                            bytesTransferred += copied
                                            reconnectAttempt = 0
                                            emitProgressSnapshot(bytesTransferred, force = true)
                                            repository.markSynced(
                                                SyncedFileEntity(
                                                    fileKey = fileKey,
                                                    folderId = file.folderId,
                                                    fileName = file.name,
                                                    categoryId = category.id,
                                                    sizeBytes = file.sizeBytes,
                                                    lastModifiedMs = file.lastModifiedMs,
                                                    remotePath = remotePath,
                                                    uploadedAt = System.currentTimeMillis()
                                                )
                                            )
                                        } catch (cancel: CancellationException) {
                                            throw cancel
                                        } catch (fileEx: Exception) {
                                            if (isTransientConnectionError(fileEx) && reconnectAttempt < maxReconnects) {
                                                throw fileEx
                                            }
                                            failed++
                                            lastErrorMsg = fileEx.localizedMessage ?: "Chyba při nahrávání ${file.name}"
                                        }
                                    }
                                }
                            }
                        }
                    }
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (ex: Exception) {
                    sessionError = ex
                }

                if (sessionError == null) {
                    break
                }
                if (!isTransientConnectionError(sessionError) || reconnectAttempt >= maxReconnects) {
                    throw sessionError
                }

                reconnectAttempt++
                val backoffMs = when (reconnectAttempt) {
                    1 -> 1500L
                    2 -> 3000L
                    else -> 5000L
                }
                onProgress(
                    ActiveBackupProgress(
                        isRunning = true,
                        phaseText = "Obnovuji spojení po výpadku sítě ($reconnectAttempt/$maxReconnects)…",
                        processedCount = uploadedKeys.size,
                        totalCount = pending.size,
                        uploadedCount = uploaded,
                        skippedCount = skipped,
                        bytesTransferred = bytesTransferred,
                        totalBytesToUpload = totalBytesToUpload,
                        percent = if (totalBytesToUpload > 0L) {
                            ((bytesTransferred * 100L) / totalBytesToUpload).toInt().coerceIn(0, 100)
                        } else 0
                    )
                )
                delay(backoffMs)
            }

            val status = when {
                failed == 0 -> "SUCCESS"
                uploaded > 0 || skipped > 0 -> "PARTIAL"
                else -> "ERROR"
            }
            val message = when (status) {
                "SUCCESS" -> "Nahráno $uploaded, přeskočeno $skipped (již zálohováno)."
                "PARTIAL" -> "Nahráno $uploaded, přeskočeno $skipped, chyby: $failed. $lastErrorMsg"
                else -> lastErrorMsg.ifBlank { "Žádný soubor se nepodařilo nahrát." }
            }

            val result = BackupRunEntity(
                startedAt = startedAt,
                finishedAt = System.currentTimeMillis(),
                triggerType = triggerType,
                status = status,
                uploadedCount = uploaded,
                skippedCount = skipped,
                failedCount = failed,
                bytesTransferred = bytesTransferred,
                targetPath = targetBase,
                message = message
            )
            repository.recordRun(result)
            result
        } catch (cancel: CancellationException) {
            val cancelled = BackupRunEntity(
                startedAt = startedAt,
                finishedAt = System.currentTimeMillis(),
                triggerType = triggerType,
                status = "CANCELLED",
                uploadedCount = uploaded,
                skippedCount = skipped,
                failedCount = failed,
                bytesTransferred = bytesTransferred,
                targetPath = targetBase,
                message = "Záloha byla přerušena uživatelem."
            )
            repository.recordRun(cancelled)
            throw cancel
        } catch (ex: Exception) {
            val mapped = mapSmbError(ex, settings.pcHost.trim(), settings.port, NetworkScanner.getLocalIpv4(context))
            val detail = listOfNotNull(mapped.message, mapped.hint).joinToString(" ")
            recordFailure(startedAt, triggerType, targetBase, detail)
        } finally {
            runCatching { if (wifiLock?.isHeld == true) wifiLock.release() }
            runCatching { if (wakeLock?.isHeld == true) wakeLock.release() }
        }
    }

    private fun isTransientConnectionError(ex: Throwable): Boolean {
        var cur: Throwable? = ex
        while (cur != null) {
            if (cur is SocketTimeoutException || cur is ConnectException || cur is IOException) {
                val msg = cur.message.orEmpty()
                if (msg.contains("LOGON_FAILURE", ignoreCase = true) ||
                    msg.contains("ACCESS_DENIED", ignoreCase = true) ||
                    msg.contains("BAD_NETWORK_NAME", ignoreCase = true)
                ) {
                    return false
                }
                return true
            }
            val name = cur.javaClass.simpleName
            val msg = cur.message.orEmpty()
            if (name.contains("Transport", ignoreCase = true) ||
                msg.contains("timed out", ignoreCase = true) ||
                msg.contains("broken pipe", ignoreCase = true) ||
                msg.contains("connection reset", ignoreCase = true) ||
                msg.contains("closed", ignoreCase = true) ||
                msg.contains("network is unreachable", ignoreCase = true) ||
                msg.contains("disconnected", ignoreCase = true)
            ) {
                return true
            }
            cur = cur.cause
        }
        return false
    }

    private suspend fun recordFailure(
        startedAt: Long,
        triggerType: String,
        targetPath: String,
        message: String
    ): BackupRunEntity {
        val run = BackupRunEntity(
            startedAt = startedAt,
            finishedAt = System.currentTimeMillis(),
            triggerType = triggerType,
            status = "ERROR",
            uploadedCount = 0,
            skippedCount = 0,
            failedCount = 0,
            bytesTransferred = 0L,
            targetPath = targetPath,
            message = message
        )
        repository.recordRun(run)
        return run
    }

    private suspend fun scanFolderCandidates(folder: SourceFolderEntity): List<LocalFileCandidate> {
        val result = mutableListOf<LocalFileCandidate>()
        val treeUri = Uri.parse(folder.treeUri)
        val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
        if (rootDocId != null) {
            val ok = traverseTreeFast(folder.id, treeUri, rootDocId, "", result)
            if (ok) return result
            result.clear()
        }
        val root = DocumentFile.fromTreeUri(context, treeUri) ?: return result
        traverseDocumentTreeFallback(folder.id, root, "", result)
        return result
    }

    private suspend fun traverseTreeFast(
        folderId: Long,
        treeUri: Uri,
        parentDocId: String,
        relativePath: String,
        out: MutableList<LocalFileCandidate>
    ): Boolean {
        currentCoroutineContext().ensureActive()
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            DocumentsContract.Document.COLUMN_FLAGS
        )
        val cursor = runCatching {
            context.contentResolver.query(childrenUri, projection, null, null, null)
        }.getOrNull() ?: return false

        val subDirs = mutableListOf<Pair<String, String>>()
        cursor.use { c ->
            val idIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
            val sizeIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
            val modIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
            val flagsIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_FLAGS)
            while (c.moveToNext()) {
                val docId = if (idIdx >= 0) c.getString(idIdx) else null
                val name = if (nameIdx >= 0) c.getString(nameIdx) else null
                if (docId.isNullOrEmpty() || name.isNullOrEmpty() || name.startsWith(".")) continue
                val mime = if (mimeIdx >= 0) c.getString(mimeIdx) else null
                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                    val nextRel = if (relativePath.isEmpty()) name else "$relativePath/$name"
                    subDirs.add(docId to nextRel)
                } else {
                    val flags = if (flagsIdx >= 0 && !c.isNull(flagsIdx)) c.getInt(flagsIdx) else 0
                    val isVirtual = (flags and DocumentsContract.Document.FLAG_VIRTUAL_DOCUMENT) != 0
                    if (!isVirtual) {
                        val sizeBytes = if (sizeIdx >= 0 && !c.isNull(sizeIdx)) c.getLong(sizeIdx).coerceAtLeast(0L) else 0L
                        val lastMod = if (modIdx >= 0 && !c.isNull(modIdx)) c.getLong(modIdx) else 0L
                        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                        out.add(
                            LocalFileCandidate(
                                folderId = folderId,
                                uri = docUri,
                                name = name,
                                mimeType = mime,
                                sizeBytes = sizeBytes,
                                lastModifiedMs = lastMod,
                                relativeSubdir = relativePath
                            )
                        )
                    }
                }
            }
        }
        for ((subId, nextRel) in subDirs) {
            if (!traverseTreeFast(folderId, treeUri, subId, nextRel, out)) {
                return false
            }
        }
        return true
    }

    private fun traverseDocumentTreeFallback(
        folderId: Long,
        dir: DocumentFile,
        relativePath: String,
        out: MutableList<LocalFileCandidate>
    ) {
        for (child in dir.listFiles()) {
            val name = child.name ?: continue
            if (name.startsWith(".")) continue
            if (child.isDirectory) {
                val nextRel = if (relativePath.isEmpty()) name else "$relativePath/$name"
                traverseDocumentTreeFallback(folderId, child, nextRel, out)
            } else if (child.isFile) {
                val isVirtual = runCatching {
                    DocumentsContract.getDocumentId(child.uri).isEmpty()
                }.getOrDefault(false)
                if (!isVirtual) {
                    out.add(
                        LocalFileCandidate(
                            folderId = folderId,
                            uri = child.uri,
                            name = name,
                            mimeType = child.type,
                            sizeBytes = child.length().coerceAtLeast(0L),
                            lastModifiedMs = child.lastModified(),
                            relativeSubdir = relativePath
                        )
                    )
                }
            }
        }
    }

    private fun buildRemoteDirectory(
        deviceRoot: String,
        categoryFolder: String,
        relativeSubdir: String,
        lastModifiedMs: Long,
        sortByYearMonth: Boolean,
        preserveSubfolders: Boolean
    ): String {
        val parts = mutableListOf(deviceRoot, categoryFolder)
        if (preserveSubfolders && relativeSubdir.isNotBlank()) {
            relativeSubdir.split('/').filter { it.isNotBlank() }.forEach { segment ->
                parts.add(BackupSettings.sanitizeWindowsSegment(segment))
            }
        } else if (sortByYearMonth && lastModifiedMs > 0L) {
            val cal = Calendar.getInstance().apply { timeInMillis = lastModifiedMs }
            val year = cal.get(Calendar.YEAR).toString()
            val month = String.format("%02d", cal.get(Calendar.MONTH) + 1)
            parts.add(year)
            parts.add(month)
        }
        return parts.joinToString("\\")
    }

    private fun ensureDirectoryRecursive(
        share: DiskShare,
        relativePath: String,
        ensuredCache: MutableSet<String>? = null
    ) {
        val segments = relativePath.split('\\').filter { it.isNotBlank() }
        var current = ""
        for (segment in segments) {
            current = if (current.isEmpty()) segment else "$current\\$segment"
            if (ensuredCache != null && current in ensuredCache) continue
            if (!share.folderExists(current)) {
                share.mkdir(current)
            }
            ensuredCache?.add(current)
        }
    }

    /**
     * Uploads a local SAF document using pipelined asynchronous SMB2 WRITE requests
     * (up to 4 chunks of up to 1 MB in flight simultaneously) to saturate Wi-Fi bandwidth.
     */
    private suspend fun uploadFileToSharePipelined(
        share: DiskShare,
        uri: Uri,
        remotePath: String,
        chunkSize: Int,
        onBytesWritten: (Long) -> Unit = {}
    ): Long {
        val input = context.contentResolver.openInputStream(uri)
            ?: throw IOException("Nelze otevřít místní soubor ke čtení.")
        val maxInFlight = 4
        var sentOffset = 0L
        var ackedBytes = 0L
        val bufferRing = Array(maxInFlight) { ByteArray(chunkSize) }
        val inFlight = ArrayDeque<Future<Long>>(maxInFlight)
        var nextSlot = 0

        input.use { stream ->
            share.openFile(
                remotePath,
                EnumSet.of(AccessMask.GENERIC_WRITE),
                EnumSet.of(FileAttributes.FILE_ATTRIBUTE_NORMAL),
                SMB2ShareAccess.ALL,
                SMB2CreateDisposition.FILE_OVERWRITE_IF,
                null
            ).use { remoteFile ->
                try {
                    while (true) {
                        currentCoroutineContext().ensureActive()

                        // Drain the oldest in-flight write before reusing its buffer slot
                        if (inFlight.size >= maxInFlight) {
                            val written = inFlight.removeFirst().get(60, TimeUnit.SECONDS)
                            ackedBytes += written
                            onBytesWritten(ackedBytes)
                        }

                        val buffer = bufferRing[nextSlot]
                        var filled = 0
                        while (filled < chunkSize) {
                            val read = stream.read(buffer, filled, chunkSize - filled)
                            if (read <= 0) break
                            filled += read
                        }
                        if (filled <= 0) break

                        val future = remoteFile.writeAsync(buffer, sentOffset, 0, filled)
                        inFlight.addLast(future)
                        sentOffset += filled
                        nextSlot = (nextSlot + 1) % maxInFlight
                    }

                    while (inFlight.isNotEmpty()) {
                        currentCoroutineContext().ensureActive()
                        val written = inFlight.removeFirst().get(60, TimeUnit.SECONDS)
                        ackedBytes += written
                        onBytesWritten(ackedBytes)
                    }
                } catch (ex: Throwable) {
                    while (inFlight.isNotEmpty()) {
                        runCatching { inFlight.removeFirst().cancel(true) }
                    }
                    throw ex
                }
            }
        }
        return ackedBytes
    }

    private fun mapSmbError(
        ex: Throwable,
        host: String = "",
        port: Int = 445,
        localIp: String? = null
    ): ConnectionTestResult.Error {
        val raw = ex.message.orEmpty()
        val targetInfo = if (host.isNotBlank()) " ($host:$port)" else ""
        val localInfo = if (!localIp.isNullOrBlank()) " Tento telefon má IP $localIp." else ""
        return when {
            ex is UnknownHostException -> ConnectionTestResult.Error(
                message = "Počítač nebyl nalezen$targetInfo.",
                hint = "Zkontrolujte IP adresu PC nebo použijte tlačítko Najít PC v síti.$localInfo"
            )
            ex is ConnectException || ex is SocketTimeoutException -> ConnectionTestResult.Error(
                message = "Nelze se spojit s portem SMB $port$targetInfo.",
                hint = "Detail: ${ex.javaClass.simpleName}.$localInfo Ověřte, že PC i telefon jsou ve stejné síti (bez VPN a izolace klientů) a že neběží aplikace v cloudovém emulátoru."
            )
            raw.contains("LOGON_FAILURE", ignoreCase = true) ||
                raw.contains("ACCESS_DENIED", ignoreCase = true) -> ConnectionTestResult.Error(
                message = "Přístup zamítnut – neplatné jméno, heslo nebo oprávnění.",
                hint = "Použijte lokální účet Windows 11 s oprávněním Čtení/Zápis na sdílené složce."
            )
            raw.contains("BAD_NETWORK_NAME", ignoreCase = true) -> ConnectionTestResult.Error(
                message = "Sdílená složka s tímto názvem na PC neexistuje.",
                hint = "Zkontrolujte název sdílení (bez lomítek, např. ZalohyTelefonu)."
            )
            raw.contains("signature", ignoreCase = true) ||
                raw.contains("signing", ignoreCase = true) ||
                raw.contains("guest", ignoreCase = true) -> ConnectionTestResult.Error(
                message = "Windows 11 vyžaduje podepisování SMB nebo blokuje účet Guest.",
                hint = "V záložce Návod najdete PowerShell příkaz pro Windows 11 24H2 nebo zadejte uživatelský účet."
            )
            else -> ConnectionTestResult.Error(
                message = "Chyba připojení$targetInfo: ${raw.ifBlank { ex.javaClass.simpleName }}",
                hint = "Zkontrolujte nastavení sdílení, účtu a firewallu ve Windows 11.$localInfo"
            )
        }
    }
}
