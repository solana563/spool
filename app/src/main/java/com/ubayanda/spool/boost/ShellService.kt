package com.ubayanda.spool.boost

import androidx.annotation.Keep
import com.ubayanda.spool.IShellService
import kotlin.system.exitProcess

/** Runs inside the Shizuku process with adb (shell) privileges. */
@Keep
class ShellService : IShellService.Stub() {
    override fun destroy() {
        exitProcess(0)
    }

    override fun exec(command: String): String = try {
        val process = ProcessBuilder("sh", "-c", command).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().readText().trim()
        "${process.waitFor()}\n$output"
    } catch (e: Exception) {
        "-1\n${e.message}"
    }
}
