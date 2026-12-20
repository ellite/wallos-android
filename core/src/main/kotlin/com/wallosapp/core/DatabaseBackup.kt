package com.wallosapp.core

import java.io.InputStream
import java.io.OutputStream

/*
 * The administrator's backup of the whole installation: the database and every
 * upload. The server asks for the password too, as an API key alone must not be
 * enough to take every account's password hash and keys.
 */

fun WallosServer.backUpDatabase(password: String, out: OutputStream) {
    client.saveFile("api/admin/backup.php", mapOf("current_password" to password), out)
}

/** Replaces every account with the backup's, API keys included. */
fun WallosServer.restoreDatabase(password: String, backup: InputStream) {
    client.sendFile("api/admin/restore.php", mapOf("current_password" to password), "backup.zip", backup)
}
