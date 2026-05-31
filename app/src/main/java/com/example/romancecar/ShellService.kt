package com.example.romancecar

// Shizukuのシェル権限（uid 2000）で動くUserService
// このクラスはShizukuがAPKのClassLoaderから直接ロードするため、Manifestへの登録不要
class ShellService : IShellService.Stub() {
    override fun exec(cmd: Array<String>): Boolean {
        return try {
            val process = Runtime.getRuntime().exec(cmd)
            process.waitFor() == 0
        } catch (e: Exception) {
            false
        }
    }
}
