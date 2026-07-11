package com.example.util

import android.content.Context
import android.net.Uri
import android.util.Log
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.zip.InflaterInputStream

object PdfTextExtractor {
    private const val TAG = "PdfTextExtractor"

    fun extractTextFromPdfUri(context: Context, uri: Uri): String {
        return try {
            context.contentResolver.openInputStream(uri)?.use { inputStream ->
                extractTextFromPdfStream(inputStream)
            } ?: "Error: Unable to open file stream."
        } catch (e: Exception) {
            Log.e(TAG, "Failed to read PDF Uri", e)
            "Error parsing PDF: ${e.localizedMessage}"
        }
    }

    fun extractTextFromPdfStream(inputStream: InputStream): String {
        val pdfBytes = inputStream.readBytes()
        val textBuilder = StringBuilder()

        try {
            var index = 0
            while (index < pdfBytes.size) {
                // Seek to find a 'stream' block
                val streamStart = findSequence(pdfBytes, "stream".toByteArray(), index)
                if (streamStart == -1) break

                val streamContentStart = streamStart + 6 // Skip 'stream'
                // Handle optional trailing CR/LF
                var dataStart = streamContentStart
                if (pdfBytes[dataStart] == '\r'.code.toByte()) dataStart++
                if (pdfBytes[dataStart] == '\n'.code.toByte()) dataStart++

                val streamEnd = findSequence(pdfBytes, "endstream".toByteArray(), dataStart)
                if (streamEnd == -1) {
                    index = streamContentStart
                    continue
                }

                val compressedLength = streamEnd - dataStart
                if (compressedLength > 0) {
                    val streamBytes = pdfBytes.copyOfRange(dataStart, streamEnd)
                    
                    // Check if this stream is flate-compressed
                    val isFlate = isFlateCompressed(pdfBytes, streamStart)
                    val decompressed = if (isFlate) {
                        decompressFlate(streamBytes)
                    } else {
                        streamBytes
                    }

                    if (decompressed != null) {
                        val parsedText = parseTextFromDecompressedStream(decompressed)
                        if (parsedText.trim().isNotEmpty()) {
                            textBuilder.append(parsedText).append("\n")
                        }
                    }
                }
                index = streamEnd + 9 // Move past 'endstream'
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error in binary PDF scanner, falling back to regex scanner", e)
        }

        // Fallback: If binary scanner produced little to no results, do a regex/string scanner
        val rawText = textBuilder.toString().trim()
        if (rawText.length < 50) {
            val fallbackText = fallbackTextScan(pdfBytes)
            if (fallbackText.isNotEmpty()) {
                return fallbackText
            }
        }

        return if (rawText.isNotEmpty()) rawText else "Empty PDF or unreadable text blocks."
    }

    private fun findSequence(source: ByteArray, target: ByteArray, startIndex: Int): Int {
        if (target.isEmpty()) return -1
        for (i in startIndex..source.size - target.size) {
            var found = true
            for (j in target.indices) {
                if (source[i + j] != target[j]) {
                    found = false
                    break
                }
            }
            if (found) return i
        }
        return -1
    }

    private fun isFlateCompressed(pdfBytes: ByteArray, streamStartIndex: Int): Boolean {
        // Look backwards up to 300 bytes from the stream start to inspect the object dictionary for /FlateDecode
        val lookbackLimit = maxOf(0, streamStartIndex - 300)
        val dictionaryHeader = String(pdfBytes.copyOfRange(lookbackLimit, streamStartIndex), Charsets.US_ASCII)
        return dictionaryHeader.contains("/FlateDecode") || dictionaryHeader.contains("/Flate")
    }

    private fun decompressFlate(compressed: ByteArray): ByteArray? {
        return try {
            // Trim standard PDF whitespace padding if present
            var offset = 0
            if (compressed.size > 2 && compressed[0] == 0x0D.toByte() && compressed[1] == 0x0A.toByte()) {
                offset = 2
            } else if (compressed.size > 1 && (compressed[0] == 0x0D.toByte() || compressed[0] == 0x0A.toByte())) {
                offset = 1
            }

            val bais = ByteArrayInputStream(compressed, offset, compressed.size - offset)
            val inflater = InflaterInputStream(bais)
            val baos = ByteArrayOutputStream()
            val buffer = ByteArray(4096)
            var len: Int
            while (inflater.read(buffer).also { len = it } > 0) {
                baos.write(buffer, 0, len)
            }
            baos.toByteArray()
        } catch (e: Exception) {
            // Some streams might be invalid or use a different filter, return null gracefully
            null
        }
    }

    private fun parseTextFromDecompressedStream(decompressed: ByteArray): String {
        val content = String(decompressed, Charsets.UTF_8)
        val result = StringBuilder()
        
        // Scan for text operator blocks inside BT ... ET
        var btIndex = content.indexOf("BT")
        while (btIndex != -1) {
            val etIndex = content.indexOf("ET", btIndex)
            if (etIndex == -1) break

            val textBlock = content.substring(btIndex + 2, etIndex)
            // Extract all matches inside parenthesis: (String) Tj or (String) TJ
            val matches = Regex("\\((.*?)\\)").findAll(textBlock)
            for (match in matches) {
                val value = match.groupValues[1]
                // Filter out PDF control chars
                val clean = value.replace("\\(", "(")
                    .replace("\\)", ")")
                    .replace("\\n", "\n")
                    .replace("\\r", "")
                result.append(clean)
            }
            result.append(" ")
            btIndex = content.indexOf("BT", etIndex)
        }
        return result.toString()
    }

    private fun fallbackTextScan(pdfBytes: ByteArray): String {
        // Fallback ASCII scanner that pulls out any strings inside parenthesis
        val content = String(pdfBytes, Charsets.ISO_8859_1)
        val matches = Regex("\\(([a-zA-Z0-9\\s.,!?()'\"-]{5,100})\\)").findAll(content)
        val builder = StringBuilder()
        var lastAdded = ""
        for (match in matches) {
            val txt = match.groupValues[1].trim()
            if (txt != lastAdded && txt.isNotEmpty()) {
                builder.append(txt).append("\n")
                lastAdded = txt
            }
        }
        return builder.toString().trim()
    }
}
