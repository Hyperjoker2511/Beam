package com.hyperjoker.beam.ui

import android.app.Application
import android.net.Uri as AndroidUri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.hyperjoker.beam.data.BeamFile
import com.hyperjoker.beam.data.FileRepository
import com.hyperjoker.beam.data.SettingsRepository
import com.hyperjoker.beam.data.StorageLocation
import com.hyperjoker.beam.server.AssetWebAssets
import com.hyperjoker.beam.server.BeamApi
import com.hyperjoker.beam.server.BeamHttpServer
import com.hyperjoker.beam.server.HttpError
import com.hyperjoker.beam.server.ResumableInfo
import com.hyperjoker.beam.server.ResumableStartRequest
import com.hyperjoker.beam.server.ResumableUpload
import com.hyperjoker.beam.server.SharedFileData
import com.hyperjoker.beam.storage.UploadProgress
import com.hyperjoker.beam.storage.UploadStore
import com.hyperjoker.beam.util.NetworkUtils
import com.hyperjoker.beam.wifi.WifiHotspotManager
import com.hyperjoker.beam.wifi.WifiUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class ServerStatus { STARTING, RUNNING, FAILED }

data class BeamUiState(
    val files: List<BeamFile> = emptyList(),
    val preferredPort: Int = BeamHttpServer.DEFAULT_PORT,
    val actualPort: Int? = null,
    val portWasBusy: Boolean = false,
    val ipAddress: String? = null,
    val serverStatus: ServerStatus = ServerStatus.STARTING,
    val serverError: String? = null,
    val saveLocation: StorageLocation = StorageLocation.PUBLIC,
    val newFilesCount: Int = 0,
    val activeUploads: List<UploadProgress> = emptyList(),
    val pinEnabled: Boolean = false,
    val pin: String = "",
    val lastError: String? = null,
    val pinnedFrameId: String? = null,
    val shareCode: String? = null,
    val shareFileIds: List<String> = emptyList(),
    val shareExpiresAt: Long = 0L,
    val tvFiles: List<BeamFile> = emptyList(),
    val freeBytes: Long = 0L,
    val totalBytes: Long = 0L,
) {
    /** Full address for the phone, or null when there is no network or server yet. */
    val address: String?
        get() {
            val ip = ipAddress ?: return null
            val port = actualPort ?: return null
            return "http://$ip:$port"
        }

    val activePort: Int
        get() = actualPort ?: preferredPort

    /** True when the PIN is on and has exactly 4 digits. */
    val pinActive: Boolean
        get() = pinEnabled && pin.length == 4
}

class BeamViewModel(application: Application) : AndroidViewModel(application) {
    private val settings = SettingsRepository(application)
    private val repository = FileRepository(application)
    private val assets = AssetWebAssets(application)

    val wifiManager = WifiHotspotManager(application, settings)
    val wifiState: StateFlow<WifiUiState> = wifiManager.state

    private val uploadProgress = MutableStateFlow<Map<String, UploadProgress>>(emptyMap())
    private var progressPruneJob: Job? = null

    private val _uiState = MutableStateFlow(
        BeamUiState(
            preferredPort = settings.port,
            saveLocation = settings.storageLocation,
            pinEnabled = settings.pinEnabled,
            pin = settings.pin,
            lastError = settings.lastError,
            pinnedFrameId = settings.pinnedFrameId,
        ),
    )
    val uiState: StateFlow<BeamUiState> = _uiState.asStateFlow()

    /** Short messages for the TV snackbar. */
    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 24)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    /** Text notes sent from the phone. Shown as a popup on the TV. */
    private val _noteEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val noteEvents: SharedFlow<String> = _noteEvents.asSharedFlow()

    private val uploadStore: UploadStore by lazy {
        UploadStore(
            context = getApplication(),
            repository = repository,
            settings = settings,
            onStored = { file ->
                repository.add(file)
                viewModelScope.launch {
                    delay(250)
                    refreshStorage()
                }
            },
            onProgress = { progress -> handleUploadProgress(progress) },
        )
    }

    private val api = object : BeamApi {
        override fun listFiles() = uploadStore.listFiles()

        override fun findFile(id: String) =
            (repository.snapshot().firstOrNull { it.id == id }
                ?: _uiState.value.tvFiles.firstOrNull { it.id == id })?.toServerInfo()

        override fun openFileContent(id: String): SharedFileData? {
            val file = repository.snapshot().firstOrNull { it.id == id }
                ?: _uiState.value.tvFiles.firstOrNull { it.id == id }
                ?: return null
            return uploadStore.sharedDataFor(file)
        }

        override fun openUpload(fileName: String, mimeType: String) =
            uploadStore.openUpload(fileName, mimeType)

        override fun startResumable(request: ResumableStartRequest) =
            uploadStore.startResumable(request)

        override fun getResumable(uploadId: String): ResumableUpload? =
            uploadStore.getResumable(uploadId)

        override fun getResumableStatus(uploadId: String): ResumableInfo? =
            uploadStore.getResumableStatus(uploadId)

        override fun abortResumable(uploadId: String) = uploadStore.abortResumable(uploadId)

        override fun getStatus() = uploadStore.getStatus()

        override fun onNote(text: String) {
            _noteEvents.tryEmit(text.take(500))
        }
    }

    private val serverLock = Any()
    private var server: BeamHttpServer? = null
    private var badgeJob: Job? = null

    @Volatile
    private var closed = false

    init {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                repository.load()
                uploadStore.cleanupLeftoverTemps()
            }
            _uiState.update { it.copy(files = repository.files.value) }

            launch {
                repository.files.collect { files ->
                    _uiState.update { state ->
                        val pinnedExists = state.pinnedFrameId?.let { id -> files.any { it.id == id } } ?: false
                        if (state.pinnedFrameId != null && !pinnedExists) {
                            settings.pinnedFrameId = null
                        }
                        state.copy(
                            files = files,
                            pinnedFrameId = if (state.pinnedFrameId != null && pinnedExists) state.pinnedFrameId else null,
                        )
                    }
                    pruneShareIfEmpty(files)
                }
            }
            launch {
                repository.arrivals.collect { file -> onFileArrived(file) }
            }

            startServer(settings.port)
            refreshStorage()

            launch {
                while (isActive) {
                    delay(ADDRESS_POLL_MS)
                    val ip = withContext(Dispatchers.IO) { NetworkUtils.findLocalIpv4() }
                    if (ip != _uiState.value.ipAddress) {
                        _uiState.update { it.copy(ipAddress = ip) }
                    }
                }
            }
        }
    }

    private fun handleUploadProgress(progress: UploadProgress) {
        val updated = progress.copy(updatedAt = System.currentTimeMillis())
        val map = uploadProgress.value.toMutableMap()
        if (updated.active) {
            map[updated.uploadId] = updated
        } else {
            map.remove(updated.uploadId)
        }
        uploadProgress.value = map
        publishActiveUploads()
        if (map.isNotEmpty() && progressPruneJob?.isActive != true) {
            progressPruneJob = viewModelScope.launch {
                while (isActive && uploadProgress.value.isNotEmpty()) {
                    delay(PROGRESS_PRUNE_MS)
                    val now = System.currentTimeMillis()
                    val kept = uploadProgress.value.filterValues { now - it.updatedAt < PAUSED_UPLOAD_KEEP_MS }
                    if (kept.size != uploadProgress.value.size) {
                        uploadProgress.value = kept
                        publishActiveUploads()
                    }
                }
            }
        }
    }

    private fun publishActiveUploads() {
        val active = uploadProgress.value.values.sortedBy { it.name }
        _uiState.update { it.copy(activeUploads = active) }
    }

    private fun onFileArrived(file: BeamFile) {
        _uiState.update { it.copy(newFilesCount = it.newFilesCount + 1) }
        _messages.tryEmit("New file: ${file.name} - saved to ${file.savedPath}")
        badgeJob?.cancel()
        badgeJob = viewModelScope.launch {
            delay(NEW_BADGE_MS)
            _uiState.update { it.copy(newFilesCount = 0) }
        }
    }

    private fun startServer(port: Int) {
        if (closed) return
        _uiState.update { it.copy(serverStatus = ServerStatus.STARTING, serverError = null) }
        viewModelScope.launch(Dispatchers.IO) {
            synchronized(serverLock) {
                if (closed) return@synchronized
                server?.stop()
                server = null
                val newServer = BeamHttpServer(
                    preferredPort = port,
                    assets = assets,
                    api = api,
                    logger = { message -> Log.d(TAG, message) },
                    pinProvider = {
                        if (settings.pinEnabled && settings.pin.length == 4) settings.pin else null
                    },
                    onError = { message -> onServerError(message) },
                )
                try {
                    val actualPort = newServer.start()
                    if (closed) {
                        newServer.stop()
                        return@synchronized
                    }
                    server = newServer
                    val ip = NetworkUtils.findLocalIpv4()
                    _uiState.update {
                        it.copy(
                            serverStatus = ServerStatus.RUNNING,
                            preferredPort = port,
                            actualPort = actualPort,
                            portWasBusy = actualPort != port,
                            ipAddress = ip,
                            serverError = null,
                        )
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Could not start the server", e)
                    onServerError("Could not start the server: ${e.message ?: "unknown error"}")
                    _uiState.update {
                        it.copy(
                            serverStatus = ServerStatus.FAILED,
                            preferredPort = port,
                            actualPort = null,
                            portWasBusy = false,
                            serverError = "Could not start the server. Try another port in Settings.",
                        )
                    }
                }
            }
        }
    }

    private fun onServerError(message: String) {
        settings.lastError = message
        _uiState.update { it.copy(lastError = message) }
    }

    fun clearLastError() {
        settings.lastError = null
        _uiState.update { it.copy(lastError = null) }
    }

    fun setPort(port: Int) {
        if (port !in SettingsRepository.MIN_PORT..SettingsRepository.MAX_PORT) return
        settings.port = port
        _uiState.update {
            it.copy(
                preferredPort = port,
                actualPort = null,
                serverStatus = ServerStatus.STARTING,
                serverError = null,
            )
        }
        startServer(port)
    }

    fun setStorageLocation(location: StorageLocation) {
        settings.storageLocation = location
        _uiState.update { it.copy(saveLocation = location) }
        refreshStorage()
    }

    fun refreshStorage() {
        if (closed) return
        viewModelScope.launch {
            val status = withContext(Dispatchers.IO) {
                runCatching { uploadStore.getStatus() }.getOrNull()
            } ?: return@launch
            _uiState.update {
                it.copy(
                    freeBytes = status.freeBytes,
                    totalBytes = status.totalBytes,
                )
            }
        }
    }

    fun refreshAddress() {
        viewModelScope.launch {
            val ip = withContext(Dispatchers.IO) { NetworkUtils.findLocalIpv4() }
            _uiState.update { it.copy(ipAddress = ip) }
        }
    }

    // ------------------------------------------------------------- PIN

    fun setPinEnabled(enabled: Boolean) {
        if (enabled && settings.pin.length != 4) {
            _messages.tryEmit("Set a 4-digit PIN first, then turn the PIN on.")
            return
        }
        settings.pinEnabled = enabled
        _uiState.update { it.copy(pinEnabled = enabled) }
        _messages.tryEmit(if (enabled) "PIN is on. The phone must enter it once." else "PIN is off.")
    }

    fun setPin(pin: String) {
        val clean = pin.filter { it.isDigit() }.take(4)
        settings.pin = clean
        _uiState.update { it.copy(pin = clean) }
    }

    // ---------------------------------------------------------- Frame

    fun setPinnedFrame(fileId: String?) {
        settings.pinnedFrameId = fileId
        _uiState.update { it.copy(pinnedFrameId = fileId) }
    }

    // --------------------------------------------------------- Sharing

    fun createShare(fileIds: List<String>): Boolean {
        val currentServer = synchronized(serverLock) { server }
        if (currentServer == null) {
            _messages.tryEmit("The server is still starting. Try again in a moment.")
            return false
        }
        val oldCode = _uiState.value.shareCode
        if (oldCode != null) runCatching { currentServer.revokeShare(oldCode) }
        return try {
            val entry = currentServer.createShare(fileIds)
            _uiState.update {
                it.copy(
                    shareCode = entry.code,
                    shareFileIds = entry.fileIds,
                    shareExpiresAt = entry.expiresAt,
                )
            }
            true
        } catch (e: HttpError) {
            _messages.tryEmit(e.message ?: "Could not make a receive link.")
            false
        } catch (e: Exception) {
            _messages.tryEmit(e.message ?: "Could not make a receive link. Try again.")
            false
        }
    }

    fun closeShare() {
        val code = _uiState.value.shareCode
        if (code != null) {
            val currentServer = synchronized(serverLock) { server }
            runCatching { currentServer?.revokeShare(code) }
        }
        _uiState.update { it.copy(shareCode = null, shareFileIds = emptyList(), shareExpiresAt = 0L) }
    }

    /** Adds files picked from TV storage to the picker for this app session. */
    fun addTvFiles(files: List<BeamFile>) {
        if (files.isEmpty()) return
        val ids = files.map { it.id }.toSet()
        _uiState.update { state ->
            state.copy(tvFiles = files + state.tvFiles.filterNot { it.id in ids })
        }
        _messages.tryEmit(
            if (files.size == 1) "Added 1 file from TV." else "Added ${files.size} files from TV.",
        )
    }

    private fun pruneShareIfEmpty(files: List<BeamFile>) {
        val state = _uiState.value
        val code = state.shareCode ?: return
        val tvIds = state.tvFiles.map { it.id }.toSet()
        if (state.shareFileIds.none { id -> files.any { it.id == id } || id in tvIds }) {
            val currentServer = synchronized(serverLock) { server }
            runCatching { currentServer?.revokeShare(code) }
            _uiState.update {
                it.copy(shareCode = null, shareFileIds = emptyList(), shareExpiresAt = 0L)
            }
        }
    }

    // ------------------------------------------------------ Receive / Wi-Fi

    fun showMessage(text: String) {
        _messages.tryEmit(text)
    }

    fun shouldOpenReceiveOnLaunch(): Boolean = settings.receiveModeOnLaunch

    fun onReceiveOpened() {
        settings.receiveModeOnLaunch = true
        wifiManager.autoJoinRemembered()
        refreshStorage()
    }

    fun joinNoticeShown(): Boolean = settings.joinNoticeShown

    fun markJoinNoticeShown() {
        settings.joinNoticeShown = true
    }

    fun scanWifi() = wifiManager.scan()

    fun joinWifi(ssid: String, password: String) = wifiManager.join(ssid, password)

    fun checkWifiNow() = wifiManager.checkNow()

    fun startTvHotspot() = wifiManager.startTvHotspot()

    fun stopTvHotspot() = wifiManager.stopTvHotspot()

    // ---------------------------------------------------------- Files

    fun deleteFile(file: BeamFile) {
        val removed = repository.remove(file.id) ?: return
        viewModelScope.launch {
            withContext(Dispatchers.IO) { deleteBytes(removed) }
            refreshStorage()
            _messages.tryEmit("Deleted ${removed.name}")
        }
    }

    fun clearAll() {
        val removed = repository.removeAll()
        if (removed.isEmpty()) return
        viewModelScope.launch {
            withContext(Dispatchers.IO) { removed.forEach { deleteBytes(it) } }
            refreshStorage()
            _messages.tryEmit("All files were removed from the TV.")
        }
    }

    private fun deleteBytes(file: BeamFile) {
        runCatching {
            val uri = AndroidUri.parse(file.uri)
            if (uri.scheme == "file") {
                uri.path?.let { File(it).delete() }
            } else {
                getApplication<Application>().contentResolver.delete(uri, null, null)
            }
        }.onFailure { error ->
            Log.w(TAG, "Could not delete ${file.name}: ${error.message}")
        }
    }

    override fun onCleared() {
        closed = true
        wifiManager.close()
        synchronized(serverLock) {
            server?.stop()
            server = null
        }
        super.onCleared()
    }

    companion object {
        private const val TAG = "Beam"
        private const val ADDRESS_POLL_MS = 3_000L
        private const val NEW_BADGE_MS = 9_000L
        private const val PROGRESS_PRUNE_MS = 5_000L
        private const val PAUSED_UPLOAD_KEEP_MS = 10L * 60L * 1000L
    }
}
