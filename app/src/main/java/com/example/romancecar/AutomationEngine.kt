package com.example.romancecar

import android.content.Context
import android.content.Intent
import android.util.Log
import kotlinx.coroutines.delay
import java.time.LocalDate

class AutomationEngine(private val context: Context) {

    companion object {
        const val TARGET_PACKAGE = "jp.odakyu.emot"
        private const val TAG = "AutomationEngine"
        private const val SCREEN_LOAD_MS = 3000L
        private const val ACTION_MS = 1000L
        private const val MAX_FORCE_STOP_RETRY = 3
        private const val MAX_TRAIN_SEARCH = 3
    }

    private val service get() = RomanceCarAccessibilityService.instance

    // 位置情報権限（「アプリの使用時のみ」相当）
    private val LOCATION_PERMISSIONS = listOf(
        "android.permission.ACCESS_FINE_LOCATION",
        "android.permission.ACCESS_COARSE_LOCATION"
    )

    // ━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━
    // メインエントリーポイント
    // ━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━

    suspend fun run(): Result<String> = runCatching {
        AutomationStatus.reset()
        // 起動前に位置情報権限を付与しておき、システムダイアログを出さない
        grantLocationPermission()
        AutomationStatus.update("対象アプリを起動中...")
        launchTargetApp()
        delay(SCREEN_LOAD_MS)

        val state = waitForKnownState()
        AutomationStatus.update("画面検出: ${state.displayName()}")
        when (state) {
            ScreenState.TOP_LOGGED_IN -> executeMainTask()
            ScreenState.TOP_LOGIN_REQUIRED -> handleLoginRequired()
            ScreenState.LOGIN_INITIAL -> {
                AutomationStatus.update("初回ログイン画面を検出 - ログインフロー開始...")
                performFullLogin()
            }
            else -> throw Exception("起動後の画面が不明: $state\n画面テキスト: ${service?.getAllText()?.take(200)}")
        }
    }.also { result ->
        result.onSuccess { AutomationStatus.update("完了: $it") }
        result.onFailure { AutomationStatus.update("エラー: ${it.message}") }
    }

    private suspend fun waitForKnownState(maxRetries: Int = 5): ScreenState {
        repeat(maxRetries) { attempt ->
            handleLocationPermissionIfPresent()
            dismissModalAdIfPresent()
            val state = detectState()
            val screenText = service?.getAllText() ?: ""
            Log.d(TAG, "waitForKnownState attempt=${attempt + 1} state=$state text=${screenText.take(200)}")
            if (state != ScreenState.UNKNOWN) return state
            AutomationStatus.update("画面読み込み待機中... (${attempt + 1}/$maxRetries)")
            delay(SCREEN_LOAD_MS)
        }
        return detectState()
    }

    // ━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━
    // メインタスク（画面2→3→4）
    // ━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━

    private suspend fun executeMainTask(): String {
        AutomationStatus.update("予約画面へ移動中...")
        navigateToRomanceCarBooking()
        delay(SCREEN_LOAD_MS)

        val s2 = detectState()
        AutomationStatus.update("画面検出: ${s2.displayName()}")
        check(s2 == ScreenState.ROMANCE_CAR_BOOKING) { "予約画面への遷移に失敗" }

        AutomationStatus.update("予約フォームを入力中...")
        fillBookingForm()
        delay(ACTION_MS)
        AutomationStatus.update("空席照会へ をタップ")
        clickNode("空席照会へ", "空席照会")
        delay(SCREEN_LOAD_MS)

        val s3 = detectState()
        AutomationStatus.update("画面検出: ${s3.displayName()}")
        check(s3 == ScreenState.SEAT_SEARCH_RESULT) { "空席照会画面への遷移に失敗" }

        AutomationStatus.update("さがみ90号を探しています...")
        selectSagami90()
        delay(SCREEN_LOAD_MS)

        val s4 = detectState()
        AutomationStatus.update("画面検出: ${s4.displayName()}")
        check(s4 == ScreenState.SEAT_SELECTION) { "座席選択画面への遷移に失敗" }

        AutomationStatus.update("窓側を選択して次へ...")
        selectWindowSeat()

        return "タスク完了"
    }

    // ━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━
    // 画面2: 予約フォーム
    // ━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━

    private suspend fun fillBookingForm() {
        setDateField()
        delay(ACTION_MS)
        setTimeField()
        delay(ACTION_MS)
        setStationFields()
        delay(ACTION_MS)
        agreeToTerms()
    }

    private suspend fun setDateField() {
        AutomationStatus.update("乗車日を設定中...")
        val svc = requireService()
        // カレンダーピッカーを開く
        svc.findClickableNodeByText("乗車日")?.let { svc.clickNode(it) }
        delay(800)
        // 今日の日付をタップ（デフォルトで今日が入っているが念のため）
        val today = LocalDate.now().dayOfMonth.toString()
        svc.findClickableNodeByText("今日")?.let { svc.clickNode(it) }
            ?: svc.findClickableNodeByText(today)?.let { svc.clickNode(it) }
        delay(300)
        // 確定
        svc.findClickableNodeByText("設定")?.let { svc.clickNode(it) }
            ?: svc.findClickableNodeByText("OK")?.let { svc.clickNode(it) }
    }

    private suspend fun setTimeField() {
        AutomationStatus.update("時間を設定中（9時）...")
        val svc = requireService()
        // 時間フィールドをタップしてピッカーを開く
        svc.findClickableNodeByText("出発時間")?.let { svc.clickNode(it) }
            ?: svc.findClickableNodeByText("時間")?.let { svc.clickNode(it) }
        delay(800)
        // キーボード入力モードに切り替え
        val keyboardBtn = svc.findClickableNodeByText("キーボード入力モードに切り替え")
            ?: svc.findClickableNodeByText("テキスト入力モードに切り替え")
            ?: svc.findClickableNodeByText("キーボード入力に切り替え")
            ?: svc.findClickableNodeByText("キーボード")
        keyboardBtn?.let { svc.clickNode(it) }
        delay(500)
        // 時を入力（EditTextのcontentDescription="時"を想定）
        val hourField = svc.findClickableNodeByText("時") ?: svc.findNodeByText("時")
        hourField?.let { svc.clickNode(it); svc.inputText(it, "09") }
        delay(300)
        // 分を入力
        val minField = svc.findClickableNodeByText("分") ?: svc.findNodeByText("分")
        minField?.let { svc.clickNode(it); svc.inputText(it, "00") }
        delay(300)
        // 確定
        svc.findClickableNodeByText("設定")?.let { svc.clickNode(it) }
            ?: svc.findClickableNodeByText("OK")?.let { svc.clickNode(it) }
    }

    private suspend fun setStationFields() {
        AutomationStatus.update("駅を選択中（海老名→新宿）...")
        val svc = requireService()
        svc.findClickableNodeByText("出発駅")?.let { svc.clickNode(it) }
        delay(800)
        svc.findClickableNodeByText("海老名")?.let { svc.clickNode(it) }
        delay(ACTION_MS)
        svc.findClickableNodeByText("到着駅")?.let { svc.clickNode(it) }
        delay(800)
        svc.findClickableNodeByText("新宿")?.let { svc.clickNode(it) }
    }

    private suspend fun agreeToTerms() {
        AutomationStatus.update("利用規約に同意中...")
        val svc = requireService()
        val node = svc.findClickableNodeByText("利用規約に同意")
            ?: svc.findClickableNodeByText("同意")
        node?.let { svc.clickNode(it) }
    }

    // ━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━
    // 画面3: さがみ90号
    // ━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━

    private suspend fun selectSagami90() {
        val svc = requireService()
        repeat(MAX_TRAIN_SEARCH) { attempt ->
            val trainNode = svc.findClickableNodeByText("さがみ90号")
            if (trainNode != null) {
                svc.clickNode(trainNode)
                return
            }
            Log.d(TAG, "さがみ90号が見つからず、次の列車を確認 (試行 ${attempt + 1}/$MAX_TRAIN_SEARCH)")
            val nextBtn = svc.findClickableNodeByText("次の列車")
                ?: svc.findClickableNodeByText("次へ")
                ?: throw Exception("次の列車ボタンが見つかりません")
            svc.clickNode(nextBtn)
            delay(SCREEN_LOAD_MS)
        }
        throw Exception("さがみ90号が $MAX_TRAIN_SEARCH 回探しても見つかりませんでした")
    }

    // ━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━
    // 画面4: 座席選択
    // ━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━

    private suspend fun selectWindowSeat() {
        val svc = requireService()
        val windowNode = svc.findClickableNodeByText("窓側を優先")
            ?: svc.findClickableNodeByText("窓側")
        windowNode?.let { svc.clickNode(it) }
        delay(ACTION_MS)
        svc.findClickableNodeByText("次へ")?.let { svc.clickNode(it) }
    }

    // ━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━
    // ログイン問題のハンドリング
    // ━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━

    /**
     * トップ画面で「ログインしてください」が表示された場合の再ログイン手順。
     *   1. 強制終了 → 再起動 を最大3回（軽い対処。データは消さない）
     *   2. 解決しなければ pm clear でデータ全消去 → 起動 → ログインからやり直し
     */
    private suspend fun handleLoginRequired(): String {
        AutomationStatus.update("「ログインしてください」を検出 - 再ログイン手順を開始...")
        if (!ShizukuHelper.bindAndWait()) {
            throw Exception("Shizuku UserService に接続できません。Shizukuが起動中か確認してください")
        }

        // 手順1: 強制終了 → 再起動（最大3回）
        repeat(MAX_FORCE_STOP_RETRY) { attempt ->
            AutomationStatus.update("強制終了リトライ ${attempt + 1}/$MAX_FORCE_STOP_RETRY")
            Log.d(TAG, "強制終了リトライ ${attempt + 1}/$MAX_FORCE_STOP_RETRY")
            ShizukuHelper.forceStop(TARGET_PACKAGE)
            delay(1000)
            launchTargetApp()
            delay(SCREEN_LOAD_MS)

            when (val state = waitForKnownState()) {
                ScreenState.TOP_LOGGED_IN, ScreenState.ROMANCE_CAR_BOOKING -> {
                    AutomationStatus.update("再起動でログイン状態が回復 - タスク実行へ")
                    return executeMainTask()
                }
                ScreenState.TOP_LOGIN_REQUIRED -> {
                    Log.d(TAG, "再起動後もログイン要求のまま (試行 ${attempt + 1})")
                    // 次のリトライへ
                }
                ScreenState.LOGIN_INITIAL -> {
                    // 想定外にデータが消えていた場合はそのままログインフローへ
                    return performFullLogin()
                }
                else -> Log.d(TAG, "再起動後の画面: $state - リトライ継続")
            }
        }

        // 手順2: pm clear → 再ログイン
        AutomationStatus.update("強制終了で解決せず - pm clear でデータを全消去して再ログインします")
        Log.d(TAG, "pm clear を実行してデータを全消去します")
        ShizukuHelper.clearAppData(TARGET_PACKAGE)
        delay(1000)
        // pm clearで権限がリセットされるため、起動前に再付与してダイアログを防ぐ
        grantLocationPermission()
        launchTargetApp()
        delay(SCREEN_LOAD_MS)

        return performFullLogin()
    }

    // ━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━
    // 再ログインフロー
    // ━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━

    private suspend fun performFullLogin(): String {
        handleLocationPermissionIfPresent()

        // 起動直後の画面で分岐（初回画面 or トップ画面）
        when (detectState()) {
            // 初回画面: 新規登録・ログインに進む → ログイン画面へ
            ScreenState.LOGIN_INITIAL -> {
                AutomationStatus.update("初回ログイン画面 - 新規登録・ログインに進む...")
                clickNode("新規登録・ログインに進む")
                delay(SCREEN_LOAD_MS)
            }
            // トップ画面（ログインしてください）: ハンバーガーメニュー → アカウント登録・ログイン
            ScreenState.TOP_LOGIN_REQUIRED -> {
                AutomationStatus.update("トップ画面 - ハンバーガーメニューを開く...")
                if (!tapHamburgerMenu()) {
                    throw Exception("ハンバーガーメニューが見つかりません")
                }
                delay(SCREEN_LOAD_MS)
                AutomationStatus.update("アカウント登録・ログイン をタップ...")
                clickNode("アカウント登録・ログイン")
                delay(SCREEN_LOAD_MS)
            }
            else -> { /* 既にログイン画面以降の場合はそのまま進む */ }
        }

        // アカウント登録・ログイン画面: 登録・ログイン ボタン → ログイン画面へ
        if (detectState() == ScreenState.ACCOUNT_REGISTER_LOGIN) {
            AutomationStatus.update("アカウント登録・ログイン画面 - 登録・ログイン をタップ...")
            clickNode("登録・ログイン")
            delay(SCREEN_LOAD_MS)
        }

        // ログイン画面: Google・Lineアカウントでログイン
        if (detectState() == ScreenState.LOGIN_PAGE) {
            AutomationStatus.update("ログイン画面 - Google・Lineアカウントでログイン をタップ...")
            clickNode("Google・Lineアカウントでログイン", "Google・LINE", "Googleでログイン")
            delay(SCREEN_LOAD_MS)
        }

        // MaaS Japan: Google を選択
        if (detectState() == ScreenState.MAAS_LOGIN) {
            AutomationStatus.update("MaaS Japan: Google をタップ...")
            clickNode("Google")
            delay(SCREEN_LOAD_MS * 2)
        }

        // Googleアカウント選択画面（複数アカウントがある場合）
        requireService().findClickableNodeByText("2ndlance@gmail.com")?.let {
            AutomationStatus.update("Googleアカウントを選択: 2ndlance@gmail.com")
            requireService().clickNode(it)
            delay(SCREEN_LOAD_MS * 2)
        }

        // 利用開始確認画面
        if (detectState() == ScreenState.LOGIN_CONFIRM) {
            clickNode("利用開始")
            delay(SCREEN_LOAD_MS)
        }

        dismissModalAdIfPresent()

        return when (detectState()) {
            ScreenState.TOP_LOGGED_IN, ScreenState.ROMANCE_CAR_BOOKING -> executeMainTask()
            else -> throw Exception("ログイン後の画面が不正: ${detectState()}")
        }
    }

    // ━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━
    // ナビゲーション
    // ━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━

    private suspend fun navigateToRomanceCarBooking() {
        // TODO: 実機でトップ画面のボタン名を確認してから正確な名前を追記
        val svc = requireService()
        val candidates = listOf("ロマンスカー", "特急", "予約・購入")
        for (label in candidates) {
            val node = svc.findClickableNodeByText(label)
            if (node != null) {
                svc.clickNode(node)
                return
            }
        }
        throw Exception("予約画面へのボタンが見つかりません (確認候補: $candidates)")
    }

    /**
     * 左上のハンバーガーメニューをタップする。
     * テキスト/contentDescription → viewId → 左上の画像ボタン座標タップ の順でフォールバック。
     */
    private fun tapHamburgerMenu(): Boolean {
        val svc = requireService()
        val node = svc.findClickableNodeByText("メニュー")
            ?: svc.findClickableNodeByText("ナビゲーションドロワーを開く")
            ?: svc.findClickableNodeByText("ナビゲーション")
            ?: svc.findClickableNodeByText("menu")
            ?: svc.findClickableNodeByText("Menu")
            ?: svc.findClickableNodeById("menu")
            ?: svc.findClickableNodeById("hamburger")
            ?: svc.findClickableNodeById("nav")
            ?: svc.findClickableNodeById("drawer")
        if (node != null) {
            svc.clickNode(node)
            return true
        }
        // フォールバック: 画面左上のテキスト無しクリック可能ノードを座標タップ
        return svc.tapTopClickableImage(topRatio = 0.2f, preferRight = false)
    }

    // ━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━
    // 位置情報権限ダイアログ（画面0）
    // ━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━

    /**
     * Shizukuの pm grant で位置情報権限を事前付与する。
     * これにより起動時のシステム権限ダイアログ自体が出なくなる。
     * Accessibilityでは別アプリ(permissioncontroller)のダイアログ検出が不安定なため、こちらを優先。
     */
    private suspend fun grantLocationPermission() {
        if (!ShizukuHelper.bindAndWait()) {
            Log.w(TAG, "Shizuku未接続のため位置情報権限の事前付与をスキップ")
            return
        }
        AutomationStatus.update("位置情報権限を事前付与中 (pm grant)...")
        LOCATION_PERMISSIONS.forEach { perm ->
            val ok = ShizukuHelper.grantPermission(TARGET_PACKAGE, perm)
            Log.d(TAG, "pm grant $perm => $ok")
        }
        delay(ACTION_MS)
    }

    /**
     * フォールバック: 万が一システムダイアログが表示された場合にAccessibilityでタップ。
     */
    private suspend fun handleLocationPermissionIfPresent() {
        val svc = service ?: return
        val isLocationDialog = svc.getAllText().contains("このデバイスの位置情報へのアクセスを")
        if (!isLocationDialog) return
        AutomationStatus.update("位置情報権限ダイアログを検出 - 許可中...")
        val btn = svc.findClickableNodeByText("アプリの使用時のみ")
            ?: svc.findClickableNodeByText("アプリを立ち上げている間許可する")
            ?: svc.findClickableNodeByText("アプリの使用中のみ許可")
            ?: svc.findClickableNodeByText("アプリを使用中のみ許可")
        btn?.let {
            svc.clickNode(it)
            delay(ACTION_MS)
        }
    }

    // ━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━
    // モーダル広告を閉じる
    // ━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━

    private suspend fun dismissModalAdIfPresent() {
        val svc = service ?: return
        delay(800)

        // デバッグ: 実機のノード構造をログ出力（閉じるボタンのid/bounds確認用）
        svc.dumpClickableNodes()

        // 1. テキスト / contentDescription で探す
        val byText = svc.findClickableNodeByText("×")
            ?: svc.findClickableNodeByText("✕")
            ?: svc.findClickableNodeByText("✗")
            ?: svc.findClickableNodeByText("閉じる")
            ?: svc.findClickableNodeByText("close")
            ?: svc.findClickableNodeByText("Close")
            ?: svc.findClickableNodeByText("dismiss")
            ?: svc.findClickableNodeByText("Dismiss")
        if (byText != null) {
            AutomationStatus.update("広告モーダルを閉じています（テキスト一致）...")
            svc.clickNode(byText)
            delay(ACTION_MS)
            return
        }

        // 2. viewId で探す（close / dismiss / btn_close など）
        val byId = svc.findClickableNodeById("close")
            ?: svc.findClickableNodeById("dismiss")
            ?: svc.findClickableNodeById("cancel")
        if (byId != null) {
            AutomationStatus.update("広告モーダルを閉じています（viewId一致）...")
            svc.clickNode(byId)
            delay(ACTION_MS)
            return
        }

        // 3. フォールバック: 画面上部のテキスト無しクリック可能ノード（黄色い丸の×）を座標タップ
        if (svc.tapTopClickableImage()) {
            AutomationStatus.update("広告モーダルを閉じています（上部の画像ボタンを座標タップ）...")
            delay(ACTION_MS)
        }
    }

    // ━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━
    // ユーティリティ
    // ━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━

    private fun detectState(): ScreenState {
        val text = service?.getAllText() ?: return ScreenState.UNKNOWN
        return ScreenState.detect(text)
    }

    private fun launchTargetApp() {
        Log.d(TAG, "launchTargetApp: $TARGET_PACKAGE")
        val intent = context.packageManager.getLaunchIntentForPackage(TARGET_PACKAGE)
            ?: throw Exception("対象アプリが見つかりません: $TARGET_PACKAGE (インストール済みか確認してください)")
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    private fun requireService(): RomanceCarAccessibilityService =
        service ?: throw Exception("Accessibility Service が起動していません")

    private fun clickNode(vararg labels: String) {
        val svc = requireService()
        for (label in labels) {
            val node = svc.findClickableNodeByText(label)
            if (node != null) {
                svc.clickNode(node)
                return
            }
        }
        throw Exception("ボタンが見つかりません: ${labels.joinToString("/")}")
    }
}