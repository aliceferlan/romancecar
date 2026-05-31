package com.example.romancecar

import android.content.ComponentName
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import kotlinx.coroutines.delay
import rikka.shizuku.Shizuku

object ShizukuHelper {

    const val REQUEST_CODE = 1001
    private const val APP_PACKAGE = "com.example.romancecar"

    @Volatile
    private var shellService: IShellService? = null

    private val serviceArgs
        get() = Shizuku.UserServiceArgs(
            ComponentName(APP_PACKAGE, ShellService::class.java.name)
        ).daemon(true).processNameSuffix("shell")

    val connection: ServiceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, service: IBinder) {
            shellService = IShellService.Stub.asInterface(service)
        }
        override fun onServiceDisconnected(name: ComponentName) {
            shellService = null
        }
    }

    fun isShizukuAvailable(): Boolean = try {
        Shizuku.pingBinder()
    } catch (e: Exception) {
        false
    }

    fun hasPermission(): Boolean =
        Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED

    fun requestPermission() {
        Shizuku.requestPermission(REQUEST_CODE)
    }

    fun bind() {
        if (isShizukuAvailable() && hasPermission()) {
            Shizuku.bindUserService(serviceArgs, connection)
        }
    }

    fun unbind() {
        runCatching { Shizuku.unbindUserService(serviceArgs, connection, false) }
        shellService = null
    }

    // daemon=true で起動済みのサービスに再接続するため通常は即時繋がる
    suspend fun bindAndWait(timeoutMs: Long = 5000): Boolean {
        if (shellService != null) return true
        bind()
        val step = 200L
        var elapsed = 0L
        while (elapsed < timeoutMs) {
            if (shellService != null) return true
            delay(step)
            elapsed += step
        }
        return shellService != null
    }

    fun forceStop(packageName: String): Boolean = exec("am", "force-stop", packageName)

    fun clearAppData(packageName: String): Boolean = exec("pm", "clear", packageName)

    fun grantPermission(packageName: String, permission: String): Boolean =
        exec("pm", "grant", packageName, permission)

    private fun exec(vararg args: String): Boolean =
        shellService?.exec(arrayOf(*args)) ?: false
}
