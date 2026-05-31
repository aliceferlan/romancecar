package com.example.romancecar

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.annotation.RequiresApi
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

class RomanceCarAccessibilityService : AccessibilityService() {

    companion object {
        var instance: RomanceCarAccessibilityService? = null
    }

    override fun onServiceConnected() {
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    override fun onInterrupt() {}

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    fun getAllText(): String {
        val sb = StringBuilder()
        windows?.forEach { window ->
            val root = window.root ?: return@forEach
            sb.append(collectText(root))
            root.recycle()
        }
        if (sb.isEmpty()) {
            rootInActiveWindow?.let { sb.append(collectText(it)) }
        }
        return sb.toString()
    }

    private fun collectText(node: AccessibilityNodeInfo): String {
        val sb = StringBuilder()
        val text = node.text?.toString() ?: node.contentDescription?.toString() ?: ""
        if (text.isNotEmpty()) sb.appendLine(text)
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            sb.append(collectText(child))
            child.recycle()
        }
        return sb.toString()
    }

    fun findNodeByText(text: String): AccessibilityNodeInfo? =
        searchAllWindows(text, requireClickable = false)

    fun findClickableNodeByText(text: String): AccessibilityNodeInfo? =
        searchAllWindows(text, requireClickable = true)

    private fun searchAllWindows(text: String, requireClickable: Boolean): AccessibilityNodeInfo? {
        windows?.forEach { window ->
            val root = window.root ?: return@forEach
            val result = searchNode(root, text, requireClickable)
            if (result != null) return result
            root.recycle()
        }
        val root = rootInActiveWindow ?: return null
        return searchNode(root, text, requireClickable)
    }

    private fun searchNode(
        node: AccessibilityNodeInfo,
        text: String,
        requireClickable: Boolean
    ): AccessibilityNodeInfo? {
        val nodeText = node.text?.toString() ?: node.contentDescription?.toString() ?: ""
        if (nodeText.contains(text) && (!requireClickable || node.isClickable)) {
            return node
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val result = searchNode(child, text, requireClickable)
            if (result != null) return result
            child.recycle()
        }
        return null
    }

    fun clickNode(node: AccessibilityNodeInfo): Boolean =
        node.performAction(AccessibilityNodeInfo.ACTION_CLICK)

    /**
     * viewIdResourceName（例: "jp.odakyu.emot:id/close_button"）の部分一致でクリック可能ノードを探す。
     */
    fun findClickableNodeById(idFragment: String): AccessibilityNodeInfo? {
        windows?.forEach { window ->
            val root = window.root ?: return@forEach
            val result = searchNodeById(root, idFragment)
            if (result != null) return result
            root.recycle()
        }
        return null
    }

    private fun searchNodeById(node: AccessibilityNodeInfo, idFragment: String): AccessibilityNodeInfo? {
        val viewId = node.viewIdResourceName ?: ""
        if (viewId.contains(idFragment, ignoreCase = true) && node.isClickable) {
            return node
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val result = searchNodeById(child, idFragment)
            if (result != null) return result
            child.recycle()
        }
        return null
    }

    /**
     * テキストの無いクリック可能ノード（画像ボタン等）を画面上部から探す。
     * 広告モーダルの「黄色い丸に白いバツ」閉じるボタンを座標タップするためのフォールバック。
     * @param topRatio 画面の上から何割の範囲を対象にするか（0.0〜1.0）
     */
    fun tapTopClickableImage(topRatio: Float = 0.4f, preferRight: Boolean = true): Boolean {
        val screenH = resources.displayMetrics.heightPixels
        val limitY = (screenH * topRatio).toInt()
        var best: Rect? = null
        windows?.forEach { window ->
            val root = window.root ?: return@forEach
            collectImageButtons(root, limitY) { rect ->
                // より上を優先。同じ高さなら preferRight に応じて左右どちらかを優先（×は右上、メニューは左上）
                val cur = best
                val better = cur == null || rect.top < cur.top ||
                    (rect.top == cur.top && if (preferRight) rect.right > cur.right else rect.left < cur.left)
                if (better) best = rect
            }
            root.recycle()
        }
        val target = best ?: return false
        Log.d("AccessibilityService", "上部の画像ボタンを座標タップ(preferRight=$preferRight): $target")
        tap(target.exactCenterX(), target.exactCenterY())
        return true
    }

    private fun collectImageButtons(
        node: AccessibilityNodeInfo,
        limitY: Int,
        onFound: (Rect) -> Unit
    ) {
        val text = node.text?.toString() ?: node.contentDescription?.toString() ?: ""
        if (node.isClickable && text.isEmpty()) {
            val rect = Rect()
            node.getBoundsInScreen(rect)
            // 上部にあり、極端に大きくない（=ボタンサイズ）ものを候補に
            if (rect.top in 0..limitY && rect.width() in 1..300 && rect.height() in 1..300) {
                onFound(rect)
            }
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            collectImageButtons(child, limitY, onFound)
            child.recycle()
        }
    }

    /**
     * デバッグ用：クリック可能ノードを全てログ出力（class / viewId / desc / bounds）。
     */
    fun dumpClickableNodes() {
        Log.d("AccessibilityService", "===== クリック可能ノード一覧 =====")
        windows?.forEach { window ->
            val root = window.root ?: return@forEach
            dumpNode(root)
            root.recycle()
        }
        Log.d("AccessibilityService", "===== ここまで =====")
    }

    private fun dumpNode(node: AccessibilityNodeInfo) {
        if (node.isClickable) {
            val rect = Rect()
            node.getBoundsInScreen(rect)
            Log.d(
                "AccessibilityService",
                "class=${node.className} id=${node.viewIdResourceName} " +
                    "text=${node.text} desc=${node.contentDescription} bounds=$rect"
            )
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            dumpNode(child)
            child.recycle()
        }
    }

    fun inputText(node: AccessibilityNodeInfo, text: String): Boolean {
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        return node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    fun scrollForward(node: AccessibilityNodeInfo): Boolean =
        node.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)

    fun tap(x: Float, y: Float) {
        val path = Path().apply { moveTo(x, y) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 100))
            .build()
        dispatchGesture(gesture, null, null)
    }

    @RequiresApi(Build.VERSION_CODES.R)
    suspend fun takeScreenshot(): Bitmap? = suspendCancellableCoroutine { cont ->
        takeScreenshot(
            android.view.Display.DEFAULT_DISPLAY,
            mainExecutor,
            object : TakeScreenshotCallback {
                override fun onSuccess(screenshot: ScreenshotResult) {
                    val bitmap = Bitmap.wrapHardwareBuffer(
                        screenshot.hardwareBuffer,
                        screenshot.colorSpace
                    )?.copy(Bitmap.Config.ARGB_8888, false)
                    screenshot.hardwareBuffer.close()
                    cont.resume(bitmap)
                }
                override fun onFailure(errorCode: Int) {
                    cont.resume(null)
                }
            }
        )
    }

    fun getCurrentPackageName(): String? =
        rootInActiveWindow?.packageName?.toString()
}