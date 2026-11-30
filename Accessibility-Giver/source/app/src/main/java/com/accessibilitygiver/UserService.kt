package com.accessibilitygiver

import android.content.Context
import androidx.annotation.Keep
import kotlin.system.exitProcess

/**
 * Started by Shizuku in its own process, running as shell (adb) or root.
 * Shell holds WRITE_SECURE_SETTINGS and can `pm grant` development permissions.
 */
class UserService() : IUserService.Stub() {

    /** Shizuku 13+ prefers a constructor that takes a Context. */
    @Keep
    @Suppress("UNUSED_PARAMETER")
    constructor(context: Context) : this()

    override fun destroy() {
        exitProcess(0)
    }

    override fun exec(command: Array<String>?): String {
        if (command == null || command.isEmpty()) throw IllegalArgumentException("Empty command")
        val process = ProcessBuilder(*command).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().use { it.readText() }
        val code = process.waitFor()
        if (code != 0) {
            throw IllegalStateException("${command.first()} exited with $code: ${output.trim()}")
        }
        return output
    }
}
