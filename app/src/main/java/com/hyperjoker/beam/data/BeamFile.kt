package com.hyperjoker.beam.data

import com.hyperjoker.beam.core.FileKind
import com.hyperjoker.beam.server.ServerFileInfo
import org.json.JSONObject

/** A file that Beam received and saved on the TV. */
data class BeamFile(
    val id: String,
    val name: String,
    val mimeType: String,
    val kind: FileKind,
    val sizeBytes: Long,
    val receivedAt: Long,
    /** content:// (MediaStore) or file:// (app folder) address. */
    val uri: String,
    /** Clear path for the UI, for example "Pictures/Beam/cat.jpg". */
    val savedPath: String,
    val sourceIp: String = "",
) {
    fun toServerInfo(): ServerFileInfo = ServerFileInfo(
        id = id,
        name = name,
        mimeType = mimeType,
        kind = kind,
        sizeBytes = sizeBytes,
        receivedAt = receivedAt,
        savedPath = savedPath,
    )

    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("name", name)
        .put("mimeType", mimeType)
        .put("kind", kind.key)
        .put("sizeBytes", sizeBytes)
        .put("receivedAt", receivedAt)
        .put("uri", uri)
        .put("savedPath", savedPath)
        .put("sourceIp", sourceIp)

    companion object {
        fun fromJson(json: JSONObject): BeamFile? {
            return try {
                val id = json.optString("id")
                val name = json.optString("name")
                val uri = json.optString("uri")
                if (id.isEmpty() || name.isEmpty() || uri.isEmpty()) return null
                BeamFile(
                    id = id,
                    name = name,
                    mimeType = json.optString("mimeType", "application/octet-stream"),
                    kind = FileKind.fromKey(json.optString("kind")),
                    sizeBytes = json.optLong("sizeBytes", 0L),
                    receivedAt = json.optLong("receivedAt", 0L),
                    uri = uri,
                    savedPath = json.optString("savedPath", name),
                    sourceIp = json.optString("sourceIp", ""),
                )
            } catch (_: Exception) {
                null
            }
        }
    }
}
