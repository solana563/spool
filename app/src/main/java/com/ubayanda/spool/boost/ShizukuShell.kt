package com.ubayanda.spool.boost

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import com.ubayanda.spool.IShellService
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku

data class ShellResult(val code: Int, val output: String) {
    // Some "cmd" tools exit 0 on failure, so check the text as well.
    val ok: Boolean
        get() = code == 0 && listOf("Exception", "Unknown command", "Error:", "not found", "denied", "not supported")
            .none { output.contains(it, ignoreCase = true) }
}

object ShizukuShell {
    enum class State { NOT_RUNNING, NEEDS_PERMISSION, READY }

    @Volatile private var service: IShellService? = null
    private val mutex = Mutex()

    fun state(): State = try {
        when {
            !Shizuku.pingBinder() -> State.NOT_RUNNING
            Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED -> State.NEEDS_PERMISSION
            else -> State.READY
        }
    } catch (e: Exception) {
        State.NOT_RUNNING
    }

    fun requestPermission() {
        if (state() == State.NEEDS_PERMISSION) Shizuku.requestPermission(7)
    }

    private suspend fun connect(context: Context): IShellService? = mutex.withLock {
        service?.takeIf { it.asBinder().pingBinder() }?.let { return@withLock it }
        if (state() != State.READY) return@withLock null

        val ready = CompletableDeferred<IShellService>()
        val args = Shizuku.UserServiceArgs(
            ComponentName(context.packageName, ShellService::class.java.name)
        ).daemon(false).processNameSuffix("shell").version(1)

        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                if (binder != null && binder.pingBinder()) {
                    val shell = IShellService.Stub.asInterface(binder)
                    service = shell
                    ready.complete(shell)
                }
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                service = null
            }
        }
        try {
            Shizuku.bindUserService(args, connection)
            withTimeoutOrNull(6000) { ready.await() }
        } catch (e: Exception) {
            null
        }
    }

    suspend fun run(context: Context, command: String): ShellResult = withContext(Dispatchers.IO) {
        val shell = connect(context.applicationContext)
            ?: return@withContext ShellResult(-1, "Shizuku unavailable")
        try {
            val raw = shell.exec(command)
            ShellResult(raw.substringBefore('\n').toIntOrNull() ?: -1, raw.substringAfter('\n', ""))
        } catch (e: Exception) {
            ShellResult(-1, e.message ?: "Shell call failed")
        }
    }
}
