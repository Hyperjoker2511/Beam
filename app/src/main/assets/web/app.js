/* Beam phone page. Plain JavaScript, no libraries, no network calls outside this TV. */
(function () {
    "use strict";

    var CHUNK_FALLBACK = 4 * 1024 * 1024;
    var PENDING_KEY = "beam_pending_upload";
    var PIN_KEY = "beam_session_pin";

    var fileInput = document.getElementById("fileInput");
    var resumeInput = document.getElementById("resumeInput");
    var dropzone = document.getElementById("dropzone");
    var pickedList = document.getElementById("pickedList");
    var selectedCount = document.getElementById("selectedCount");
    var progressPanel = document.getElementById("progressPanel");
    var progressLabel = document.getElementById("progressLabel");
    var progressBar = document.getElementById("progressBar");
    var progressFill = document.getElementById("progressFill");
    var progressPercent = document.getElementById("progressPercent");
    var progressSpeed = document.getElementById("progressSpeed");
    var progressDetail = document.getElementById("progressDetail");
    var resultBox = document.getElementById("resultBox");
    var sendButton = document.getElementById("sendButton");
    var sendButtonText = document.getElementById("sendButtonText");
    var refreshButton = document.getElementById("refreshButton");
    var filesCount = document.getElementById("filesCount");
    var filesStatus = document.getElementById("filesStatus");
    var filesList = document.getElementById("filesList");
    var connectionStatus = document.getElementById("connectionStatus");
    var connectionText = document.getElementById("connectionText");
    var storageInfo = document.getElementById("storageInfo");
    var brandSubtitle = document.getElementById("brandSubtitle");
    var toast = document.getElementById("toast");
    var pinPanel = document.getElementById("pinPanel");
    var pinInput = document.getElementById("pinInput");
    var pinSaveButton = document.getElementById("pinSaveButton");
    var resumePanel = document.getElementById("resumePanel");
    var resumeText = document.getElementById("resumeText");
    var resumeButton = document.getElementById("resumeButton");
    var forgetButton = document.getElementById("forgetButton");
    var noteInput = document.getElementById("noteInput");
    var noteButton = document.getElementById("noteButton");
    var noteStatus = document.getElementById("noteStatus");
    var sendView = document.getElementById("sendView");
    var shareView = document.getElementById("shareView");
    var shareHeading = document.getElementById("shareHeading");
    var shareCodeChip = document.getElementById("shareCodeChip");
    var shareStatus = document.getElementById("shareStatus");
    var shareActions = document.getElementById("shareActions");
    var shareAllButton = document.getElementById("shareAllButton");
    var shareFilesList = document.getElementById("shareFilesList");
    var shareRefreshButton = document.getElementById("shareRefreshButton");

    var state = {
        selected: [],
        files: [],
        uploading: false,
        refreshing: false,
        downloadMode: false,
        shareCode: "",
        pinRequired: false,
        noteSending: false
    };

    var uploads = {
        pin: readSession(PIN_KEY),
        resume: null,
        resumeFile: null,
        pinShown: false
    };

    var toastTimer = 0;
    var progressHideTimer = 0;
    var speedSamples = [];
    var pollFilesTimer = 0;
    var pollStatusTimer = 0;

    // ------------------------------------------------------------ Small helpers

    function readSession(key) {
        try {
            return window.sessionStorage.getItem(key) || "";
        } catch (error) {
            return "";
        }
    }

    function writeSession(key, value) {
        try {
            if (value) {
                window.sessionStorage.setItem(key, value);
            } else {
                window.sessionStorage.removeItem(key);
            }
        } catch (error) {
            /* sessionStorage can be off in private mode. The PIN still works for this page. */
        }
    }

    function readPending() {
        try {
            var raw = window.localStorage.getItem(PENDING_KEY);
            if (!raw) return null;
            var value = JSON.parse(raw);
            if (!value || typeof value.uploadId !== "string" || typeof value.name !== "string") return null;
            if (typeof value.size !== "number" || typeof value.offset !== "number") return null;
            return value;
        } catch (error) {
            return null;
        }
    }

    function writePending(pending) {
        try {
            window.localStorage.setItem(PENDING_KEY, JSON.stringify(pending));
        } catch (error) {
            /* Without localStorage, resume still works while the page stays open. */
        }
    }

    function removePending() {
        try {
            window.localStorage.removeItem(PENDING_KEY);
        } catch (error) {
            /* Nothing to clean. */
        }
    }

    function newUploadId() {
        if (window.crypto && typeof window.crypto.randomUUID === "function") {
            return window.crypto.randomUUID();
        }
        return "u" + Date.now().toString(36) + Math.random().toString(36).slice(2, 12);
    }

    function formatBytes(bytes) {
        var value = Number(bytes) || 0;
        if (value < 1024) return Math.max(0, Math.round(value)) + " B";
        var units = ["KB", "MB", "GB", "TB"];
        var index = -1;
        do {
            value = value / 1024;
            index++;
        } while (value >= 1024 && index < units.length - 1);
        var digits = value >= 100 ? 0 : 1;
        return value.toFixed(digits) + " " + units[index];
    }

    function formatSpeed(bytesPerSecond) {
        var value = Number(bytesPerSecond);
        if (!isFinite(value) || value <= 0) return "0 MB/s";
        var mb = value / (1024 * 1024);
        if (mb >= 1) return mb.toFixed(1) + " MB/s";
        return Math.round(value / 1024) + " KB/s";
    }

    function formatEta(seconds) {
        if (seconds === null || typeof seconds !== "number" || !isFinite(seconds) || seconds < 0) {
            return "Time left: --";
        }
        var sec = Math.round(seconds);
        if (sec <= 1) return "Less than 1 sec left";
        if (sec < 60) return sec + " sec left";
        if (sec < 3600) return Math.floor(sec / 60) + " min " + (sec % 60) + " sec left";
        return Math.floor(sec / 3600) + " hr " + Math.floor((sec % 3600) / 60) + " min left";
    }

    function formatTime(timestamp) {
        var time = Number(timestamp) || 0;
        if (time <= 0) return "";
        var diff = Date.now() - time;
        if (diff >= 0 && diff < 60000) return "Just now";
        if (diff >= 0 && diff < 3600000) return Math.floor(diff / 60000) + " min ago";
        if (diff >= 0 && diff < 86400000) return Math.floor(diff / 3600000) + " hr ago";
        var date = new Date(time);
        var day = date.toLocaleDateString(undefined, { day: "numeric", month: "short" });
        var clock = date.toLocaleTimeString(undefined, { hour: "2-digit", minute: "2-digit" });
        return day + ", " + clock;
    }

    function showToast(message) {
        toast.textContent = message;
        toast.classList.add("show");
        window.clearTimeout(toastTimer);
        toastTimer = window.setTimeout(function () {
            toast.classList.remove("show");
        }, 2300);
    }

    function setConnection(connected) {
        connectionStatus.classList.toggle("ok", connected === true);
        connectionStatus.classList.toggle("offline", connected === false);
        connectionText.textContent = connected === true
            ? "Connected"
            : connected === false
            ? "TV not found"
            : "Connecting";
    }

    function fileKey(file) {
        return [file.name, file.size, file.lastModified].join(":");
    }

    function networkError(message) {
        var error = new Error(message || "Could not reach the TV. Keep Beam open and check that the phone and the TV use the same Wi-Fi.");
        error.network = true;
        return error;
    }

    function escapeId(value) {
        return encodeURIComponent(String(value || ""));
    }

    // --------------------------------------------------------------- PIN helper

    function showPinPanel(show) {
        state.pinRequired = show === true;
        pinPanel.hidden = !show;
        if (show && pinInput.value !== uploads.pin && uploads.pin) {
            pinInput.value = uploads.pin;
        }
    }

    function pinHeaders(extra) {
        var headers = extra || {};
        if (uploads.pin) headers["X-Beam-Pin"] = uploads.pin;
        return headers;
    }

    function handlePinError(status, data) {
        if (status !== 401) return false;
        showPinPanel(true);
        if (data && data.code === "pin_wrong") {
            uploads.pin = "";
            writeSession(PIN_KEY, "");
            pinInput.value = "";
        }
        return true;
    }

    pinSaveButton.addEventListener("click", function () {
        var clean = String(pinInput.value || "").replace(/[^0-9]/g, "").slice(0, 4);
        pinInput.value = clean;
        if (clean.length !== 4) {
            noteStatus.textContent = "Enter the 4-digit PIN shown on the TV.";
            return;
        }
        uploads.pin = clean;
        writeSession(PIN_KEY, clean);
        noteStatus.textContent = "PIN saved for this page. Now tap Send or Resume upload.";
        showToast("PIN saved for this page.");
    });

    pinInput.addEventListener("input", function () {
        pinInput.value = String(pinInput.value || "").replace(/[^0-9]/g, "").slice(0, 4);
    });

    // --------------------------------------------------------- Status / files

    function loadStatus() {
        if (state.downloadMode) return;
        return fetch("/api/status", { cache: "no-store" })
            .then(function (response) { return response.json(); })
            .then(function (data) {
                if (!data || !data.ok) return;
                storageInfo.hidden = false;
                storageInfo.textContent = "TV free: " + formatBytes(data.freeBytes) +
                    " \u00b7 saving to " + (data.saveLocation === "public" ? "Public folders" : "App folder");
                showPinPanel(data.pinRequired === true);
                setConnection(true);
            })
            .catch(function () {
                storageInfo.hidden = false;
                storageInfo.textContent = "TV free space unknown";
            });
    }

    function postForm(path, fields) {
        var body = new URLSearchParams();
        Object.keys(fields || {}).forEach(function (key) {
            var value = fields[key];
            body.append(key, value === null || value === undefined ? "" : String(value));
        });
        return fetch(path, {
            method: "POST",
            headers: pinHeaders({ "Content-Type": "application/x-www-form-urlencoded;charset=UTF-8" }),
            body: body.toString(),
            cache: "no-store"
        }).then(function (response) {
            return response.json().catch(function () { return {}; }).then(function (data) {
                return { ok: response.ok && data && data.ok === true, status: response.status, data: data || {} };
            });
        }).catch(function () {
            throw networkError("Could not reach the TV. Keep Beam open and check your Wi-Fi, then tap Resume upload.");
        });
    }

    function showFilesState(isError, message) {
        filesStatus.hidden = false;
        filesStatus.classList.toggle("error", isError === true);
        filesStatus.textContent = message;
    }

    function makeFileRow(file) {
        var row = document.createElement("li");
        row.className = "file-row";

        var kind = file.kind === "image" || file.kind === "video" ? file.kind : "file";
        var badge = document.createElement("span");
        badge.className = "file-badge " + kind;
        badge.textContent = kind === "image" ? "PHOTO" : kind === "video" ? "VIDEO" : "FILE";
        badge.setAttribute("aria-hidden", "true");

        var info = document.createElement("div");
        info.className = "file-info";

        var name = document.createElement("p");
        name.className = "file-name";
        name.textContent = file.name || "File";

        var meta = document.createElement("p");
        meta.className = "file-meta";
        var when = formatTime(file.receivedAt);
        meta.textContent = formatBytes(file.size) + (when ? " \u00b7 " + when : "");

        var path = document.createElement("p");
        path.className = "file-path";
        path.appendChild(document.createTextNode("Saved to "));
        var pathValue = document.createElement("span");
        pathValue.textContent = file.savedPath || "TV storage";
        path.appendChild(pathValue);

        info.appendChild(name);
        info.appendChild(meta);
        info.appendChild(path);

        row.appendChild(badge);
        row.appendChild(info);
        return row;
    }

    function renderFiles(files) {
        state.files = files;
        filesCount.textContent = files.length === 1 ? "1 file" : files.length + " files";
        filesList.replaceChildren();

        if (files.length === 0) {
            showFilesState(false, "No files yet. Send the first one above.");
            return;
        }
        filesStatus.hidden = true;
        filesStatus.classList.remove("error");
        var fragment = document.createDocumentFragment();
        files.forEach(function (file) {
            fragment.appendChild(makeFileRow(file));
        });
        filesList.appendChild(fragment);
    }

    function refreshFiles(manual) {
        if (state.downloadMode || state.refreshing) return;
        state.refreshing = true;
        if (manual) {
            refreshButton.disabled = true;
            refreshButton.textContent = "Refreshing";
        }
        fetch("/api/files", { cache: "no-store" })
            .then(function (response) {
                return response.json().catch(function () { return {}; }).then(function (data) {
                    if (!response.ok || !data || !data.ok) throw new Error((data && data.error) || "Bad response");
                    return data;
                });
            })
            .then(function (data) {
                setConnection(true);
                renderFiles(Array.isArray(data.files) ? data.files : []);
                if (manual) showToast("List is up to date.");
            })
            .catch(function () {
                setConnection(false);
                if (state.files.length === 0) {
                    showFilesState(true, "Can't reach the TV. Keep Beam open on the TV, then tap Refresh.");
                } else if (manual) {
                    showToast("Could not reach the TV. Try again.");
                }
            })
            .then(function () {
                state.refreshing = false;
                if (manual) {
                    refreshButton.disabled = false;
                    refreshButton.textContent = "Refresh";
                }
            });
    }

    pollFilesTimer = window.setInterval(function () {
        if (!document.hidden && !state.uploading && !state.downloadMode) refreshFiles(false);
    }, 12000);
    pollStatusTimer = window.setInterval(function () {
        if (!document.hidden && !state.uploading && !state.downloadMode) loadStatus();
    }, 20000);

    // --------------------------------------------------------- Selected files

    function renderPicked() {
        pickedList.replaceChildren();
        pickedList.hidden = state.selected.length === 0;
        state.selected.forEach(function (file) {
            var row = document.createElement("li");
            row.className = "picked-row";

            var info = document.createElement("div");
            info.className = "picked-info";
            var name = document.createElement("p");
            name.className = "picked-name";
            name.textContent = file.name;
            var meta = document.createElement("p");
            meta.className = "picked-meta";
            meta.textContent = file.size === 0 ? "0 B (empty file)" : formatBytes(file.size);
            info.appendChild(name);
            info.appendChild(meta);

            var remove = document.createElement("button");
            remove.type = "button";
            remove.className = "remove-btn";
            remove.dataset.key = fileKey(file);
            remove.setAttribute("aria-label", "Remove " + file.name);
            remove.textContent = "\u00d7";
            remove.disabled = state.uploading;

            row.appendChild(info);
            row.appendChild(remove);
            pickedList.appendChild(row);
        });
        updateSendButton();
    }

    function updateSendButton() {
        var count = state.selected.length;
        sendButton.disabled = state.uploading || count === 0;
        if (state.uploading) {
            sendButtonText.textContent = "Sending...";
        } else if (count === 0) {
            sendButtonText.textContent = "Send to TV";
        } else if (count === 1) {
            sendButtonText.textContent = "Send 1 file";
        } else {
            sendButtonText.textContent = "Send " + count + " files";
        }
        selectedCount.textContent = count === 0
            ? "No files picked"
            : count === 1
            ? "1 file picked"
            : count + " files picked";
    }

    function addFiles(list) {
        if (state.uploading || !list) return;
        var known = {};
        state.selected.forEach(function (file) {
            known[fileKey(file)] = true;
        });
        var added = 0;
        Array.prototype.forEach.call(list, function (file) {
            var key = fileKey(file);
            if (!known[key]) {
                known[key] = true;
                state.selected.push(file);
                added++;
            }
        });
        if (added > 0) {
            hideResult();
            window.clearTimeout(progressHideTimer);
            progressPanel.hidden = true;
        }
        renderPicked();
    }

    fileInput.addEventListener("change", function () {
        addFiles(fileInput.files);
        fileInput.value = "";
    });

    dropzone.addEventListener("keydown", function (event) {
        if (state.uploading) return;
        if (event.key === "Enter" || event.key === " ") {
            event.preventDefault();
            fileInput.click();
        }
    });

    ["dragenter", "dragover"].forEach(function (name) {
        dropzone.addEventListener(name, function (event) {
            event.preventDefault();
            if (!state.uploading) dropzone.classList.add("dragging");
        });
    });
    ["dragleave", "dragend"].forEach(function (name) {
        dropzone.addEventListener(name, function (event) {
            event.preventDefault();
            dropzone.classList.remove("dragging");
        });
    });
    dropzone.addEventListener("drop", function (event) {
        event.preventDefault();
        dropzone.classList.remove("dragging");
        if (event.dataTransfer && event.dataTransfer.files) addFiles(event.dataTransfer.files);
    });

    pickedList.addEventListener("click", function (event) {
        var button = event.target.closest("button[data-key]");
        if (!button || state.uploading) return;
        var key = button.dataset.key;
        state.selected = state.selected.filter(function (file) {
            return fileKey(file) !== key;
        });
        renderPicked();
    });

    // ------------------------------------------------------------- Progress UI

    function setProgress(loaded, total, speedBytesPerSecond, etaSeconds) {
        var safeTotal = total > 0 ? total : 0;
        var safeLoaded = Math.max(0, Math.min(loaded, safeTotal > 0 ? safeTotal : loaded));
        var percent = safeTotal > 0 ? Math.max(0, Math.min(100, (safeLoaded / safeTotal) * 100)) : 100;
        var rounded = Math.round(percent);
        progressFill.style.transform = "scaleX(" + (percent / 100).toFixed(4) + ")";
        progressBar.setAttribute("aria-valuenow", String(rounded));
        progressPercent.textContent = rounded + "%";
        var speed = Number(speedBytesPerSecond) || 0;
        progressSpeed.textContent = formatSpeed(speed) + "  \u00b7  " + formatEta(etaSeconds);
        progressDetail.textContent = safeTotal > 0
            ? formatBytes(safeLoaded) + " of " + formatBytes(safeTotal)
            : formatBytes(safeLoaded);
    }

    function resetSpeedSamples() {
        speedSamples = [];
    }

    function noteBytes(loaded, now) {
        now = now || Date.now();
        speedSamples.push({ time: now, bytes: loaded });
        while (speedSamples.length > 2 && now - speedSamples[0].time > 3000) speedSamples.shift();
        if (speedSamples.length < 2) return 0;
        var elapsed = (speedSamples[speedSamples.length - 1].time - speedSamples[0].time) / 1000;
        var gained = speedSamples[speedSamples.length - 1].bytes - speedSamples[0].bytes;
        if (elapsed < 0.15 || gained <= 0) return 0;
        return gained / elapsed;
    }

    function localSpeed() {
        var now = Date.now();
        while (speedSamples.length > 2 && now - speedSamples[0].time > 3000) speedSamples.shift();
        if (speedSamples.length < 2) return 0;
        var elapsed = (speedSamples[speedSamples.length - 1].time - speedSamples[0].time) / 1000;
        var gained = speedSamples[speedSamples.length - 1].bytes - speedSamples[0].bytes;
        if (elapsed < 0.15 || gained <= 0) return 0;
        return gained / elapsed;
    }

    function hideResult() {
        resultBox.hidden = true;
        resultBox.replaceChildren();
    }

    function showSuccess(files, message) {
        resultBox.className = "result";
        resultBox.replaceChildren();
        var title = document.createElement("p");
        title.className = "result-title";
        title.textContent = message || "Files saved on the TV.";
        resultBox.appendChild(title);
        if (files && files.length > 0) {
            var list = document.createElement("ul");
            list.className = "result-lines";
            files.forEach(function (file) {
                var row = document.createElement("li");
                var name = document.createElement("strong");
                name.textContent = file.name;
                row.appendChild(name);
                row.appendChild(document.createTextNode(" \u2192 saved to " + file.savedPath));
                list.appendChild(row);
            });
            resultBox.appendChild(list);
        }
        resultBox.hidden = false;
    }

    function showError(titleText, detail) {
        resultBox.className = "result error";
        resultBox.replaceChildren();
        var title = document.createElement("p");
        title.className = "result-title";
        title.textContent = titleText || "Could not send the files";
        resultBox.appendChild(title);
        if (detail) {
            var line = document.createElement("p");
            line.className = "result-lines";
            line.textContent = detail;
            resultBox.appendChild(line);
        }
        resultBox.hidden = false;
    }

    function setUploadingUi(value) {
        state.uploading = value;
        fileInput.disabled = value;
        dropzone.classList.toggle("busy", value);
        dropzone.setAttribute("aria-disabled", value ? "true" : "false");
        resumeButton.disabled = value;
        forgetButton.disabled = value;
        renderPicked();
        renderResume();
    }

    function hideProgressSoon() {
        window.clearTimeout(progressHideTimer);
        progressHideTimer = window.setTimeout(function () {
            if (!state.uploading) {
                progressPanel.hidden = true;
                progressPanel.classList.remove("active");
            }
        }, 1200);
    }

    // ---------------------------------------------------------- Resume panel

    function renderResume() {
        var pending = uploads.resume;
        if (!pending || state.uploading) {
            resumePanel.hidden = true;
            return;
        }
        resumePanel.hidden = false;
        var total = Number(pending.size) || 0;
        var offset = Math.max(0, Math.min(Number(pending.offset) || 0, total > 0 ? total : Number(pending.offset) || 0));
        var inMemory = uploads.resumeFile !== null;
        if (total > 0 && offset >= total) {
            resumeText.textContent = "\"" + pending.name + "\" arrived on the TV, but the save step did not finish. Tap Resume upload to try the save again. If the phone page reloaded, pick the same file again first.";
        } else {
            resumeText.textContent = "\"" + pending.name + "\" stopped at " + formatBytes(offset) + " of " + formatBytes(total) +
                (inMemory
                    ? ". Tap Resume upload to continue from the last byte the TV received."
                    : ". Tap Resume upload, then pick the same file again to continue from the last byte the TV received.");
        }
        resumeButton.textContent = inMemory ? "Resume upload" : "Pick file and resume";
    }

    function setResume(pending, file) {
        uploads.resume = pending;
        uploads.resumeFile = file || null;
        if (pending) writePending(pending);
        renderResume();
    }

    function clearResume(abortRemote) {
        var pending = uploads.resume;
        uploads.resume = null;
        uploads.resumeFile = null;
        removePending();
        renderResume();
        if (abortRemote && pending && pending.uploadId && uploads.pin) {
            postForm("/api/upload/abort", { uploadId: pending.uploadId }).catch(function () {});
        }
    }

    resumeButton.addEventListener("click", function () {
        if (state.uploading || !uploads.resume) return;
        if (uploads.resumeFile) {
            startResume(uploads.resumeFile);
        } else {
            resumeInput.click();
        }
    });

    resumeInput.addEventListener("change", function () {
        var file = resumeInput.files && resumeInput.files[0];
        resumeInput.value = "";
        if (!uploads.resume || state.uploading) return;
        if (!file) return;
        var pending = uploads.resume;
        if (file.name !== pending.name || file.size !== pending.size) {
            showError(
                "That is a different file",
                "Pick \"" + pending.name + "\" (" + formatBytes(pending.size) + ") again so the upload can continue. A file with a different name or size can't resume it."
            );
            return;
        }
        startResume(file);
    });

    forgetButton.addEventListener("click", function () {
        if (state.uploading) return;
        clearResume(true);
        hideResult();
        showToast("Paused upload removed.");
    });

    function startResume(file) {
        if (state.uploading || !uploads.resume) return;
        var pending = uploads.resume;
        resetSpeedSamples();
        setUploadingUi(true);
        hideResult();
        progressPanel.hidden = false;
        progressPanel.classList.add("active");
        progressLabel.textContent = "Resuming \"" + pending.name + "\"";
        uploadOne(file, pending.uploadId, function (error, saved) {
            setUploadingUi(false);
            progressPanel.classList.remove("active");
            if (error) {
                if (error.resumable) {
                    setResume(buildPendingForError(file, error), error.keepFile === false ? null : file);
                }
                showError(error.title, error.message);
                hideProgressSoon();
                refreshFiles(false);
                loadStatus();
                return;
            }
            clearResume(false);
            setProgress(file.size, file.size, 0, 0);
            progressSpeed.textContent = "Upload complete";
            showSuccess(saved || [], "File saved on the TV.");
            hideProgressSoon();
            refreshFiles(false);
            loadStatus();
        });
    }

    // -------------------------------------------------------- Chunk upload core

    function xhrChunk(uploadId, offset, blob, onProgress) {
        return new Promise(function (resolve, reject) {
            var xhr = new XMLHttpRequest();
            xhr.open("POST", "/api/upload/chunk?uploadId=" + escapeId(uploadId) + "&offset=" + offset, true);
            xhr.setRequestHeader("Content-Type", "application/octet-stream");
            if (uploads.pin) xhr.setRequestHeader("X-Beam-Pin", uploads.pin);
            xhr.upload.onprogress = function (event) {
                if (onProgress) onProgress(event.loaded || 0);
            };
            xhr.onload = function () {
                var data = null;
                try {
                    data = JSON.parse(xhr.responseText || "{}");
                } catch (error) {
                    data = null;
                }
                resolve({ status: xhr.status, data: data || {} });
            };
            xhr.onerror = function () {
                reject(networkError("The connection to the TV stopped. The part already sent is safe. Tap Resume upload to continue."));
            };
            xhr.onabort = function () {
                reject(networkError("The upload was stopped. Tap Resume upload to continue."));
            };
            xhr.send(blob);
        });
    }

    function buildPendingForError(file, error, uploadId) {
        var base = uploads.resume || {};
        return {
            uploadId: error.uploadId || uploadId || base.uploadId || newUploadId(),
            name: file.name,
            size: file.size,
            lastModified: file.lastModified || 0,
            offset: typeof error.offset === "number" ? error.offset : (base.offset || 0),
            mime: file.type || base.mime || ""
        };
    }

    function failUpload(file, pending, uploadId, title, message, resumable, keepFile) {
        var info = {
            title: title,
            message: message,
            resumable: resumable === true,
            keepFile: keepFile !== false,
            uploadId: uploadId || (uploads.resume && uploads.resume.uploadId) || "",
            offset: typeof pending.offset === "number" ? pending.offset : 0
        };
        return info;
    }

    function uploadOne(file, forcedUploadId, done) {
        var uploadId = forcedUploadId || newUploadId();
        var total = file.size;
        var offset = 0;
        var chunkSize = CHUNK_FALLBACK;
        var name = file.name || "file";
        var serverRetries = 0;

        function updateSpeed(loaded, serverSpeed, serverEta) {
            var speed = Number(serverSpeed);
            if (!isFinite(speed) || speed <= 0) speed = localSpeed();
            var eta = (serverEta === null || serverEta === undefined) ? null : Number(serverEta);
            if (eta === null && speed > 0 && total > 0) eta = Math.max(0, (total - loaded) / speed);
            setProgress(loaded, total, speed, eta);
        }

        function fail(title, message, resumable, keepFile) {
            done(failUpload(file, {
                uploadId: uploadId,
                offset: uploads.resume && uploads.resume.uploadId === uploadId ? uploads.resume.offset : offset
            }, uploadId, title, message, resumable, keepFile));
        }

        function beginStart(resumeOffset) {
            progressLabel.textContent = "Starting \"" + name + "\"...";
            progressSpeed.textContent = "0 MB/s  \u00b7  Time left: --";
            postForm("/api/upload/start", {
                name: name,
                mime: file.type || "",
                size: file.size,
                uploadId: uploadId
            }).then(function (res) {
                if (!res.ok) {
                    if (handlePinError(res.status, res.data)) {
                        fail("PIN needed", res.data.error || "Enter the 4-digit PIN shown on the TV, then tap Resume upload.", true, true);
                        return;
                    }
                    if (res.status === 507) {
                        fail("TV is out of space", res.data.error || "The TV is out of space. Free some space, then tap Resume upload.", true, true);
                        return;
                    }
                    clearResume(false);
                    fail("Could not start the upload", res.data.error || "The TV refused the upload. Try again.", false, false);
                    return;
                }
                var data = res.data;
                uploadId = data.uploadId || uploadId;
                total = Number(data.sizeBytes);
                if (!isFinite(total) || total < 0) total = file.size;
                chunkSize = Number(data.chunkSize) || CHUNK_FALLBACK;
                offset = Number(data.offset) || 0;
                if (offset < 0 || offset > total) offset = 0;

                if (data.completed === true) {
                    var already = Array.isArray(data.files) && data.files.length ? data.files : (data.file ? [data.file] : []);
                    clearResume(false);
                    setProgress(total, total, 0, 0);
                    progressSpeed.textContent = "Already on the TV";
                    done(null, already);
                    return;
                }

                setResume({
                    uploadId: uploadId,
                    name: name,
                    size: file.size,
                    lastModified: file.lastModified || 0,
                    offset: offset,
                    mime: file.type || ""
                }, file);
                resetSpeedSamples();
                noteBytes(offset);
                if (total === 0) {
                    finishUpload();
                    return;
                }
                if (offset > 0) {
                    showToast("Resuming from " + formatBytes(offset) + " already on the TV.");
                }
                progressLabel.textContent = "Sending \"" + name + "\"";
                updateSpeed(offset, data.speedBytesPerSecond, data.etaSeconds);
                nextChunk();
            }).catch(function (error) {
                fail("Could not reach the TV", error.message, true, true);
            });
        }

        function nextChunk() {
            if (offset >= total) {
                finishUpload();
                return;
            }
            var chunkEnd = Math.min(offset + chunkSize, total);
            var blob = file.slice(offset, chunkEnd);
            var chunkStart = offset;
            progressLabel.textContent = "Sending \"" + name + "\"";
            xhrChunk(uploadId, chunkStart, blob, function (loadedInChunk) {
                var sent = Math.min(chunkStart + loadedInChunk, chunkEnd);
                noteBytes(sent);
                var speed = localSpeed();
                var eta = speed > 0 && total > 0 ? (total - sent) / speed : null;
                setProgress(sent, total, speed, eta);
            }).then(function (res) {
                var data = res.data || {};
                if (res.status === 200 && data.ok === true) {
                    var next = Number(data.offset);
                    if (!isFinite(next) || next <= chunkStart) {
                        fail("Upload stopped", "The TV did not report the new position. Tap Resume upload to continue.", true, true);
                        return;
                    }
                    offset = Math.min(next, total);
                    serverRetries = 0;
                    if (uploads.resume && uploads.resume.uploadId === uploadId) {
                        uploads.resume.offset = offset;
                        uploads.resume.size = file.size;
                        writePending(uploads.resume);
                    }
                    noteBytes(offset);
                    updateSpeed(offset, data.speedBytesPerSecond, data.etaSeconds);
                    nextChunk();
                    return;
                }
                if (handlePinError(res.status, data)) {
                    fail("PIN needed", data.error || "Enter the 4-digit PIN shown on the TV, then tap Resume upload.", true, true);
                    return;
                }
                if (res.status === 409 && typeof data.offset === "number") {
                    offset = Math.max(0, Math.min(Number(data.offset), total));
                    if (uploads.resume && uploads.resume.uploadId === uploadId) {
                        uploads.resume.offset = offset;
                        writePending(uploads.resume);
                    }
                    nextChunk();
                    return;
                }
                if (res.status === 507) {
                    if (typeof data.offset === "number" && uploads.resume) {
                        uploads.resume.offset = data.offset;
                    }
                    fail("TV is out of space", data.error || "The TV is out of space. Free some space, then tap Resume upload.", true, true);
                    return;
                }
                if ((res.status === 500 || res.status === 0) && typeof data.offset === "number") {
                    offset = Math.max(0, Math.min(Number(data.offset), total));
                    if (uploads.resume && uploads.resume.uploadId === uploadId) {
                        uploads.resume.offset = offset;
                        writePending(uploads.resume);
                    }
                    serverRetries++;
                    if (serverRetries <= 2) {
                        progressLabel.textContent = "Retrying \"" + name + "\"...";
                        window.setTimeout(nextChunk, 900);
                        return;
                    }
                    fail("Upload interrupted", data.error || "The upload stopped early. Tap Resume upload to continue.", true, true);
                    return;
                }
                if (res.status === 404) {
                    fail("This upload has ended", data.error || "Start the upload again.", true, true);
                    return;
                }
                clearResume(false);
                fail("Could not send the file", data.error || "The TV refused the upload. Try again.", false, false);
            }).catch(function (error) {
                fail("Connection lost", error.message || "The connection to the TV stopped. Tap Resume upload to continue.", true, true);
            });
        }

        function finishUpload() {
            progressLabel.textContent = "Finishing \"" + name + "\"...";
            progressSpeed.textContent = "Saving the file on the TV...";
            postForm("/api/upload/finish", { uploadId: uploadId }).then(function (res) {
                var data = res.data || {};
                if (res.ok) {
                    var saved = Array.isArray(data.files) && data.files.length ? data.files : (data.file ? [data.file] : []);
                    clearResume(false);
                    setProgress(total, total, 0, 0);
                    progressSpeed.textContent = "Upload complete";
                    done(null, saved);
                    return;
                }
                if (handlePinError(res.status, data)) {
                    fail("PIN needed", data.error || "Enter the 4-digit PIN shown on the TV, then tap Resume upload.", true, true);
                    return;
                }
                if (res.status === 409 && typeof data.offset === "number") {
                    offset = Math.max(0, Math.min(Number(data.offset), total));
                    if (uploads.resume && uploads.resume.uploadId === uploadId) {
                        uploads.resume.offset = offset;
                        writePending(uploads.resume);
                    }
                    nextChunk();
                    return;
                }
                if (res.status === 507) {
                    fail("TV is out of space", data.error || "The TV is out of space and could not finish saving the file. Free some space, then tap Resume upload.", true, true);
                    return;
                }
                if (res.status === 500) {
                    fail("Could not save the file", data.error || "The TV could not finish saving the file. Tap Resume upload to try again.", true, true);
                    return;
                }
                fail("Could not save the file", data.error || "The TV could not finish saving the file. Tap Resume upload to try again.", true, true);
            }).catch(function (error) {
                fail("Could not reach the TV", error.message || "The connection stopped while saving. Tap Resume upload to try again.", true, true);
            });
        }

        beginStart(0);
    }

    // ------------------------------------------------------------- Send a batch

    function startSend() {
        if (state.uploading || state.selected.length === 0) return;
        if (uploads.resume) clearResume(false);
        var files = state.selected.slice();
        state.selected = [];
        renderPicked();

        resetSpeedSamples();
        hideResult();
        window.clearTimeout(progressHideTimer);
        progressPanel.hidden = false;
        progressPanel.classList.add("active");
        setUploadingUi(true);
        setProgress(0, files[0].size, 0, null);
        progressLabel.textContent = "Starting \"" + files[0].name + "\"...";

        var savedAll = [];
        var lastMessage = "";

        function nextFile(index) {
            if (index >= files.length) {
                setUploadingUi(false);
                progressPanel.classList.remove("active");
                progressSpeed.textContent = "Upload complete";
                showSuccess(
                    savedAll,
                    savedAll.length === 1 ? "Saved 1 file." : "Saved " + savedAll.length + " files."
                );
                hideProgressSoon();
                refreshFiles(false);
                loadStatus();
                return;
            }
            var file = files[index];
            resetSpeedSamples();
            progressLabel.textContent = "Sending \"" + file.name + "\"";
            setProgress(0, file.size, 0, null);
            uploadOne(file, null, function (error, saved) {
                if (error) {
                    state.selected = files.slice(index + 1).concat(state.selected);
                    renderPicked();
                    if (error.resumable) {
                        setResume(buildPendingForError(file, error, error.uploadId), error.keepFile === false ? null : file);
                    }
                    setUploadingUi(false);
                    progressPanel.classList.remove("active");
                    showError(error.title, error.message);
                    hideProgressSoon();
                    refreshFiles(false);
                    loadStatus();
                    return;
                }
                if (saved && saved.length) savedAll = savedAll.concat(saved);
                lastMessage = "Saved " + savedAll.length + (savedAll.length === 1 ? " file." : " files.");
                nextFile(index + 1);
            });
        }

        nextFile(0);
    }

    sendButton.addEventListener("click", startSend);

    // ------------------------------------------------------------------- Notes

    function sendNote() {
        if (state.noteSending) return;
        var text = String(noteInput.value || "").trim();
        if (!text) {
            noteStatus.textContent = "Type a note first.";
            noteInput.focus();
            return;
        }
        if (text.length > 500) {
            noteStatus.textContent = "The note is too long. Use 500 letters or fewer.";
            return;
        }
        state.noteSending = true;
        noteButton.disabled = true;
        noteButton.textContent = "Sending...";
        noteStatus.textContent = "";
        fetch("/api/note", {
            method: "POST",
            headers: pinHeaders({ "Content-Type": "text/plain;charset=UTF-8" }),
            body: text,
            cache: "no-store"
        }).then(function (response) {
            return response.json().catch(function () { return {}; }).then(function (data) {
                return { ok: response.ok && data && data.ok === true, status: response.status, data: data || {} };
            });
        }).then(function (res) {
            if (res.ok) {
                noteInput.value = "";
                noteStatus.textContent = "Note sent to the TV.";
                showToast("Note sent to the TV.");
                window.setTimeout(function () {
                    if (noteStatus.textContent === "Note sent to the TV.") noteStatus.textContent = "";
                }, 4000);
                return;
            }
            if (handlePinError(res.status, res.data)) {
                noteStatus.textContent = res.data.error || "Enter the 4-digit PIN shown on the TV, then send the note again.";
                return;
            }
            noteStatus.textContent = res.data.error || "The TV did not take the note. Try again.";
        }).catch(function () {
            setConnection(false);
            noteStatus.textContent = "Could not reach the TV. Keep Beam open and check your Wi-Fi.";
        }).then(function () {
            state.noteSending = false;
            noteButton.disabled = false;
            noteButton.textContent = "Send note";
        });
    }

    noteButton.addEventListener("click", sendNote);

    // -------------------------------------------------------- Download mode (/d/code)

    function parseShareCode() {
        var match = /^\/d\/(\d{4})\/?$/.exec(window.location.pathname);
        return match ? match[1] : "";
    }

    function renderShareFiles(data) {
        var code = state.shareCode;
        var files = Array.isArray(data.files) ? data.files : [];
        shareHeading.textContent = files.length === 1 ? "1 file ready" : files.length + " files ready";
        shareFilesList.replaceChildren();
        var fragment = document.createDocumentFragment();
        files.forEach(function (file) {
            var row = document.createElement("li");
            row.className = "file-row share-row";

            var kind = file.kind === "image" || file.kind === "video" ? file.kind : "file";
            var badge = document.createElement("span");
            badge.className = "file-badge " + kind;
            badge.textContent = kind === "image" ? "PHOTO" : kind === "video" ? "VIDEO" : "FILE";
            badge.setAttribute("aria-hidden", "true");

            var info = document.createElement("div");
            info.className = "file-info";
            var name = document.createElement("p");
            name.className = "file-name";
            name.textContent = file.name || "File";
            var meta = document.createElement("p");
            meta.className = "file-meta";
            meta.textContent = formatBytes(file.size) + " \u00b7 " + (file.mimeType || "file");
            info.appendChild(name);
            info.appendChild(meta);

            var link = document.createElement("a");
            link.className = "ghost download-link";
            link.href = "/api/share/" + code + "/file/" + escapeId(file.id);
            link.setAttribute("download", file.name || "file");
            link.textContent = "Download";

            row.appendChild(badge);
            row.appendChild(info);
            row.appendChild(link);
            fragment.appendChild(row);
        });
        shareFilesList.appendChild(fragment);

        if (files.length > 1) {
            shareActions.hidden = false;
            shareAllButton.href = "/api/share/" + code + "/zip";
            shareAllButton.setAttribute("download", "Beam-files-" + code + ".zip");
        } else {
            shareActions.hidden = true;
        }
    }

    function loadShare() {
        var code = state.shareCode;
        shareStatus.hidden = false;
        shareStatus.className = "state-box";
        shareStatus.textContent = "Loading files...";
        shareFilesList.replaceChildren();
        shareActions.hidden = true;
        fetch("/api/share/" + code, { cache: "no-store" })
            .then(function (response) {
                return response.json().catch(function () { return {}; }).then(function (data) {
                    return { ok: response.ok && data && data.ok === true, status: response.status, data: data || {} };
                });
            })
            .then(function (res) {
                if (!res.ok) {
                    throw new Error(res.data.error || "This link has ended. Ask the TV for a new code.");
                }
                setConnection(true);
                shareStatus.hidden = true;
                renderShareFiles(res.data);
            })
            .catch(function (error) {
                if (error && error.message && error.message.indexOf("reach") === -1) {
                    setConnection(false);
                } else {
                    setConnection(false);
                }
                shareStatus.hidden = false;
                shareStatus.className = "state-box error";
                shareStatus.textContent = error && error.message
                    ? error.message
                    : "Could not reach the TV. Keep Beam open and check that this device uses the same Wi-Fi or hotspot.";
                shareHeading.textContent = "Link not open";
            });
    }

    shareRefreshButton.addEventListener("click", loadShare);
    shareAllButton.addEventListener("click", function () {
        showToast("ZIP download started in your browser.");
    });

    function enterShareMode(code) {
        state.downloadMode = true;
        state.shareCode = code;
        sendView.hidden = true;
        shareView.hidden = false;
        storageInfo.hidden = true;
        brandSubtitle.textContent = "Download files from your TV";
        document.title = "Beam - Download files";
        shareCodeChip.textContent = "Code " + code;
        setConnection(null);
        loadShare();
    }

    // --------------------------------------------------------------- Start up

    function startSendMode() {
        state.downloadMode = false;
        sendView.hidden = false;
        shareView.hidden = true;
        renderPicked();
        setConnection(null);
        var pending = readPending();
        if (pending) {
            uploads.resume = pending;
            uploads.resumeFile = null;
            renderResume();
        }
        loadStatus();
        refreshFiles(false);
    }

    refreshButton.addEventListener("click", function () {
        refreshFiles(true);
        loadStatus();
    });

    document.addEventListener("visibilitychange", function () {
        if (document.hidden) return;
        if (state.downloadMode) return;
        if (!state.uploading) {
            refreshFiles(false);
            loadStatus();
        }
    });

    window.addEventListener("online", function () {
        if (state.downloadMode) loadShare();
    });

    var codeFromPath = parseShareCode();
    if (codeFromPath) {
        enterShareMode(codeFromPath);
    } else {
        startSendMode();
    }
})();
