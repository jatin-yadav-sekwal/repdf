package com.pdfshelf.util

import java.security.MessageDigest

/**
 * Identity of a rendered cover.
 *
 * The cache file is named after the document's uri, size and modification time, so a
 * replaced or edited file can never masquerade as the previous version of itself.
 */
fun thumbnailKey(uri: String, sizeBytes: Long, dateModified: Long): String {
    val raw = "$uri|$sizeBytes|$dateModified"
    val digest = MessageDigest.getInstance("SHA-1").digest(raw.toByteArray())
    return buildString(digest.size * 2) {
        digest.forEach { append("%02x".format(it)) }
    }
}
