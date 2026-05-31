package com.example.romancecar

import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.romancecar.ui.theme.RomanceCar絶対取るマンTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku

class MainActivity : ComponentActivity() {

    private val shizukuPermissionListener =
        Shizuku.OnRequestPermissionResultListener { _, grantResult ->
            if (grantResult == PackageManager.PERMISSION_GRANTED) {
                ShizukuHelper.bind()
                Toast.makeText(this, "Shizuku権限が付与されました", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "Shizuku権限が拒否されました", Toast.LENGTH_SHORT).show()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Shizuku.addRequestPermissionResultListener(shizukuPermissionListener)
        // 既に権限がある場合はすぐにUserServiceをバインド
        if (ShizukuHelper.isShizukuAvailable() && ShizukuHelper.hasPermission()) {
            ShizukuHelper.bind()
        }
        enableEdgeToEdge()
        setContent {
            RomanceCar絶対取るマンTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { padding ->
                    MainScreen(
                        modifier = Modifier.padding(padding),
                        onRequestShizukuPermission = { ShizukuHelper.requestPermission() },
                        onTestShizuku = { testShizuku() },
                        onOpenAccessibilitySettings = { openAccessibilitySettings() },
                        onScheduleTask = { TaskScheduler.scheduleNext(this) },
                        onCancelTask = { TaskScheduler.cancel(this) },
                        onRunNow = { runAutomationNow() }
                    )
                }
            }
        }
    }

    override fun onDestroy() {
        Shizuku.removeRequestPermissionResultListener(shizukuPermissionListener)
        // daemon=true のためサービス自体は生き続けるが、コネクションはクリア
        ShizukuHelper.unbind()
        super.onDestroy()
    }

    private fun testShizuku(): String {
        if (!ShizukuHelper.isShizukuAvailable()) return "Shizuku が起動していません"
        if (!ShizukuHelper.hasPermission()) return "権限がありません。「Shizuku権限を要求」をタップしてください"
        val ok = ShizukuHelper.clearAppData("jp.odakyu.emot")
        return if (ok) "pm clear 成功" else "pm clear 失敗"
    }

    private fun openAccessibilitySettings() {
        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }

    private fun runAutomationNow(): String {
        if (RomanceCarAccessibilityService.instance == null) {
            return "Accessibility Service が有効になっていません"
        }
        TaskScheduler.runNow(this)
        return "実行をキューに入れました（WorkManager経由）"
    }
}

@Composable
private fun MainScreen(
    modifier: Modifier = Modifier,
    onRequestShizukuPermission: () -> Unit,
    onTestShizuku: () -> String,
    onOpenAccessibilitySettings: () -> Unit,
    onScheduleTask: () -> Unit,
    onCancelTask: () -> Unit,
    onRunNow: () -> String
) {
    val scope = rememberCoroutineScope()
    var localStatus by remember { mutableStateOf("") }
    val automationStatus by AutomationStatus.current.collectAsState()
    val automationLog by AutomationStatus.log.collectAsState()
    val scrollState = rememberScrollState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(scrollState),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "ロマンスカー自動予約",
            style = MaterialTheme.typography.headlineMedium
        )

        Spacer(modifier = Modifier.height(4.dp))

        // 自動化の現在の状態（大きく表示）
        Text(
            text = "現在の画面・操作",
            style = MaterialTheme.typography.titleSmall
        )
        Text(
            text = automationStatus,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.primary
        )

        // ログ履歴
        if (automationLog.isNotEmpty()) {
            Text(text = "実行ログ", style = MaterialTheme.typography.titleSmall)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        MaterialTheme.colorScheme.surfaceVariant,
                        shape = MaterialTheme.shapes.small
                    )
                    .padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                automationLog.forEach { line ->
                    Text(text = line, fontSize = 11.sp, lineHeight = 14.sp)
                }
            }
        }

        if (localStatus.isNotEmpty()) {
            Text(text = localStatus, style = MaterialTheme.typography.bodyMedium)
        }

        Spacer(modifier = Modifier.height(8.dp))
        HorizontalDivider()
        Text(text = "Step 1: Shizuku", style = MaterialTheme.typography.titleSmall)

        Button(
            onClick = onRequestShizukuPermission,
            modifier = Modifier.fillMaxWidth()
        ) { Text("Shizuku権限を要求") }

        Button(
            onClick = {
                scope.launch {
                    localStatus = withContext(Dispatchers.IO) { onTestShizuku() }
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Shizuku疎通テスト (pm clear)") }

        HorizontalDivider()
        Text(text = "Step 2: Accessibility Service", style = MaterialTheme.typography.titleSmall)

        Button(
            onClick = onOpenAccessibilitySettings,
            modifier = Modifier.fillMaxWidth()
        ) { Text("アクセシビリティ設定を開く") }

        HorizontalDivider()
        Text(text = "Step 5: スケジュール", style = MaterialTheme.typography.titleSmall)

        Button(
            onClick = {
                onScheduleTask()
                localStatus = "翌平日4:30の実行をスケジュールしました"
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("定期実行をスケジュール (平日4:30)") }

        Button(
            onClick = {
                onCancelTask()
                localStatus = "スケジュールをキャンセルしました"
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("スケジュールをキャンセル") }

        Button(
            onClick = {
                localStatus = onRunNow()
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("今すぐ実行 (確認用)") }
    }
}