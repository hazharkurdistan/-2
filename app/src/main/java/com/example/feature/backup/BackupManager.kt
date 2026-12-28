package com.example.feature.backup

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.example.core.common.Base64Compat
import com.example.core.common.LogSanitizer
import com.example.core.common.SimpleJson
import com.example.core.database.BridgeUserSettings
import com.example.core.model.PairedDevice
import com.example.core.security.CryptoEngine
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

data class BackupExportResult(
    val fileName: String,
    val sizeBytes: Long,
    val sha256Hex: String,
    val encrypted: Boolean,
    val verified: Boolean,
    val categories: List<String>
)

/**
 * SAF-based versioned Backup & Restore engine for P1 categories:
 * - Application settings, theme, language, preferences
 * - Paired device metadata (NO private keys, NO live session tokens!)
 * - Sanitized diagnostics snapshot
 *
 * Uses PBKDF2WithHmacSHA256 (120k iterations) + AES-256-GCM when passphrase encryption is enabled.
 * Validates archive integrity and SHA-256 hash before reporting success.
 */
object BackupManager {
    private const val PBKDF2_ITERATIONS = 120_000
    private const val ARCHIVE_SCHEMA_VERSION = 1

    fun createBackupZipBytes(
        settings: BridgeUserSettings,
        pairedDevices: List<PairedDevice>,
        sanitizedDiagnosticsJson: String,
        selectedCategories: Set<String>,
        passphrase: String?
    ): Pair<ByteArray, String> {
        val entries = linkedMapOf<String, ByteArray>()
        if ("settings" in selectedCategories) {
            val s = SimpleJson.stringify(
                mapOf(
                    "role" to settings.role.wireValue,
                    "device_name" to settings.localDeviceName,
                    "language" to settings.language.code,
                    "calendar" to settings.calendarSystem.code,
                    "digits" to settings.digitStyle.code,
                    "theme_id" to settings.themeId,
                    "theme_mode" to settings.themeMode.code,
                    "font" to settings.fontChoice.code,
                    "density" to settings.densityMode.code,
                    "corner_radius" to settings.cornerRadiusDp,
                    "reduced_motion" to settings.reducedMotion,
                    "auto_reconnect" to settings.autoReconnect
                )
            )
            entries["settings.json"] = s.toByteArray(Charsets.UTF_8)
        }
        if ("pairings_meta" in selectedCategories) {
            // NEVER export raw PSKs, private keys, or live session tokens!
            val list = pairedDevices.map { d ->
                mapOf(
                    "device_id" to d.deviceId,
                    "display_name" to d.displayName,
                    "role" to d.role.wireValue,
                    "fingerprint" to d.fingerprint,
                    "paired_at" to d.pairedAtMillis,
                    "protocol_version" to d.protocolVersion,
                    "note" to "Secrets excluded; secure re-pairing required after migration"
                )
            }
            entries["pairings_metadata.json"] = SimpleJson.stringifyList(list).toByteArray(Charsets.UTF_8)
        }
        if ("diagnostics" in selectedCategories) {
            entries["diagnostics_sanitized.json"] = sanitizedDiagnosticsJson.toByteArray(Charsets.UTF_8)
        }

        val hashes = entries.mapValues { LogSanitizer.toHex(CryptoEngine.sha256(it.value)) }
        val manifest = SimpleJson.stringify(
            mapOf(
                "schema_version" to ARCHIVE_SCHEMA_VERSION,
                "created_at_ms" to System.currentTimeMillis(),
                "categories" to selectedCategories.sorted(),
                "encrypted" to (!passphrase.isNullOrBlank()),
                "file_hashes_sha256" to hashes,
                "secret_policy" to "NO_PRIVATE_KEYS_OR_TOKENS"
            )
        ).toByteArray(Charsets.UTF_8)

        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zip ->
            zip.putNextEntry(ZipEntry("manifest.json"))
            zip.write(manifest)
            zip.closeEntry()
            for ((name, data) in entries) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(data)
                zip.closeEntry()
            }
        }
        val zipBytes = baos.toByteArray()
        val finalBytes = if (!passphrase.isNullOrBlank()) {
            encryptArchive(zipBytes, passphrase)
        } else {
            zipBytes
        }
        val sha256 = LogSanitizer.toHex(CryptoEngine.sha256(finalBytes))
        return finalBytes to sha256
    }

    fun writeToSafFolder(
        context: Context,
        treeUri: Uri,
        bytes: ByteArray,
        encrypted: Boolean,
        categories: Set<String>
    ): Result<BackupExportResult> = runCatching {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val ext = if (encrypted) "bpenc" else "zip"
        val fileName = "BridgePhone_Backup_$stamp.$ext"
        val mime = if (encrypted) "application/octet-stream" else "application/zip"

        val docId = DocumentsContract.getTreeDocumentId(treeUri)
        val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
        val targetUri = DocumentsContract.createDocument(context.contentResolver, parentDocUri, mime, fileName)
            ?: throw IllegalStateException("Folder is read-only or unavailable")

        context.contentResolver.openOutputStream(targetUri)?.use { out ->
            out.write(bytes)
            out.flush()
        } ?: throw IllegalStateException("Could not open output stream for selected folder")

        // Re-read & verify SHA-256 hash before claiming success
        val readBack = context.contentResolver.openInputStream(targetUri)?.use { it.readBytes() }
            ?: throw IllegalStateException("Verification read failed")
        val origHash = LogSanitizer.toHex(CryptoEngine.sha256(bytes))
        val verifyHash = LogSanitizer.toHex(CryptoEngine.sha256(readBack))
        val verified = origHash == verifyHash && readBack.size == bytes.size

        BackupExportResult(
            fileName = fileName,
            sizeBytes = bytes.size.toLong(),
            sha256Hex = origHash,
            encrypted = encrypted,
            verified = verified,
            categories = categories.sorted()
        )
    }

    fun verifyAndReadManifest(bytes: ByteArray, passphrase: String?): Result<Map<String, Any?>> = runCatching {
        val zipBytes = if (bytes.size > 4 && bytes[0] == 'B'.code.toByte() && bytes[1] == 'P'.code.toByte() &&
            bytes[2] == 'E'.code.toByte() && bytes[3] == '1'.code.toByte()
        ) {
            require(!passphrase.isNullOrBlank()) { "Passphrase required for encrypted backup" }
            decryptArchive(bytes, passphrase)
        } else {
            bytes
        }
        val files = mutableMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                files[entry.name] = zis.readBytes()
                zis.closeEntry()
            }
        }
        val manifestBytes = files["manifest.json"] ?: throw IllegalArgumentException("Missing manifest.json")
        val manifest = SimpleJson.parseObject(String(manifestBytes, Charsets.UTF_8))
        @Suppress("UNCHECKED_CAST")
        val expectedHashes = manifest["file_hashes_sha256"] as? Map<String, String> ?: emptyMap()
        for ((name, expected) in expectedHashes) {
            val content = files[name] ?: throw IllegalArgumentException("Archive missing file $name")
            val actual = LogSanitizer.toHex(CryptoEngine.sha256(content))
            if (!actual.equals(expected, ignoreCase = true)) {
                throw SecurityException("Checksum mismatch for $name — archive corrupted")
            }
        }
        manifest
    }

    private fun encryptArchive(plainZip: ByteArray, passphrase: String): ByteArray {
        val salt = CryptoEngine.randomBytes(16)
        val iv = CryptoEngine.randomBytes(12)
        val key = deriveKey(passphrase, salt)
        val ct = CryptoEngine.aesGcmEncrypt(key, iv, plainZip, "BPE1".toByteArray(Charsets.UTF_8))
        val header = SimpleJson.stringify(
            mapOf(
                "kdf" to "PBKDF2-HMAC-SHA256",
                "iter" to PBKDF2_ITERATIONS,
                "salt" to Base64Compat.encode(salt),
                "iv" to Base64Compat.encode(iv)
            )
        ).toByteArray(Charsets.UTF_8)
        val out = ByteArrayOutputStream()
        out.write("BPE1".toByteArray(Charsets.UTF_8))
        out.write(ByteArray(4).also {
            val n = header.size
            it[0] = (n ushr 24).toByte()
            it[1] = (n ushr 16).toByte()
            it[2] = (n ushr 8).toByte()
            it[3] = n.toByte()
        })
        out.write(header)
        out.write(ct)
        return out.toByteArray()
    }

    private fun decryptArchive(raw: ByteArray, passphrase: String): ByteArray {
        val headerLen = ((raw[4].toInt() and 0xFF) shl 24) or
            ((raw[5].toInt() and 0xFF) shl 16) or
            ((raw[6].toInt() and 0xFF) shl 8) or
            (raw[7].toInt() and 0xFF)
        val headerJson = String(raw.copyOfRange(8, 8 + headerLen), Charsets.UTF_8)
        val header = SimpleJson.parseObject(headerJson)
        val salt = Base64Compat.decode(header["salt"].toString())
        val iv = Base64Compat.decode(header["iv"].toString())
        val ct = raw.copyOfRange(8 + headerLen, raw.size)
        val key = deriveKey(passphrase, salt)
        return CryptoEngine.aesGcmDecrypt(key, iv, ct, "BPE1".toByteArray(Charsets.UTF_8))
    }

    private fun deriveKey(passphrase: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, PBKDF2_ITERATIONS, 256)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    }
}
