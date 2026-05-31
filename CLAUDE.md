
# Android自動化アプリ 引き継ぎサマリー

## プロジェクト概要

特定のAndroidアプリに対して、毎日定時に一連のタスクを自動実行するアプリを開発する。 対象アプリはゲームではない業務・サービス系アプリ。

---

## 確定技術スタック

|役割|技術|
|---|---|
|画面操作|Accessibility Service|
|画面キャプチャ|MediaProjection API|
|文字認識|ML Kit Text Recognition|
|定期実行|WorkManager|
|強制停止・データ消去|Shizuku + `pm clear`|
|言語|Kotlin|

---

## ステートマシン設計

```
[START: WorkManager 定時起動]
  ↓
[対象アプリ起動]
  ↓
[画面キャプチャ + OCRで状態判定]
  ↓
  ├─ ログイン済み ──→ [タスク実行] ──→ [完了通知]
  │
  ├─ ログイン要求
  │    ↓
  │   [ログイン操作]
  │    ├─ 成功 ──→ [タスク実行]
  │    └─ 「ログイン済み」エラー検出
  │         ↓
  │        [強制終了 → 再起動] × 最大3回
  │         ↓
  │        解決しない場合
  │         ↓
  │        [pm clear → 再起動 → ログインからやり直し]
  │         ↓
  │        それでも駄目 → [エラー通知して中断]
  │
  └─ 不明な画面 ──→ [エラー通知して中断]
```

---

## セッション問題の詳細

対象アプリはセッション管理が不安定で以下の症状がある。

- 「ログインしてください」画面が出る
- ログイン操作をすると「すでにログインしています」と言われる
- 内部的にセッションが中途半端に残っている状態と推定

### 対処順序

1. 強制終了 → 再起動（最大3回リトライ）
2. それでも駄目なら `pm clear` でデータ全消去 → 再起動 → ログインからやり直し
3. それでも駄目なら通知して中断

---

## Shizuku セットアップ（Step 1 着手中）

### 端末側準備（完了想定）

- 開発者オプション有効化
- USBデバッグ有効化
- Shizuku アプリインストール済み

### Shizuku 起動コマンド（PCから一度だけ実行）

```bash
adb shell sh /sdcard/Android/data/mew.launcher.shizuku/files/start.sh
```

※端末再起動のたびに再実行が必要

### build.gradle 依存関係

```kotlin
dependencies {
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
}
```

### AndroidManifest.xml

```xml
<provider
    android:name="rikka.shizuku.ShizukuProvider"
    android:authorities="${applicationId}.shizuku"
    android:enabled="true"
    android:exported="true"
    android:multiprocess="false"
    android:permission="android.permission.INTERACT_ACROSS_USERS_FULL" />

<uses-permission android:name="moe.shizuku.manager.permission.API_V23" />
```

### 権限チェック・要求

```kotlin
fun hasShizukuPermission(): Boolean {
    return Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
}

fun requestShizukuPermission() {
    Shizuku.requestPermission(0)
}
```

### pm clear 実行

```kotlin
fun clearAppData(packageName: String): Boolean {
    return try {
        val process = Shizuku.newProcess(
            arrayOf("pm", "clear", packageName),
            null,
            null
        )
        process.waitFor() == 0
    } catch (e: Exception) {
        false
    }
}
```

---

## 開発ステップ

- [ ] **Step 1: Shizuku 疎通確認**
    - `ShizukuHelper.kt`：`pm clear` / `am force-stop` / `pm grant` 実装
    - `MainActivity` にテストボタン設置（実機でボタンを押して動作確認が必要）
    - パッケージ名：`jp.odakyu.emot`

- [ ] **Step 2: Accessibility Service 土台**
    - `RomanceCarAccessibilityService.kt`：タップ・テキスト入力・ノード検索実装
    - `takeScreenshot()`（API 30+）でスクリーンキャプチャ実装（MediaProjection不要）

- [ ] **Step 3: ML Kit OCR + 画面状態判定**
    - `OcrHelper.kt`：ML Kit 日本語テキスト認識
    - `ScreenState.kt`：OCRキーワードで画面状態を判定するenum

- [ ] **Step 4: ステートマシン実装**
    - `AutomationEngine.kt`：全フロー（通常・ログイン問題・pm clear）実装
    - ただし画面4項目のTODOが残る（下記「実機確認・調整タスク」参照）

- [ ] **Step 5: WorkManager で定期実行化**
    - `AutomationWorker.kt` + `TaskScheduler.kt`：平日4:30に一回実行 + 翌日を自動再スケジュール

---

## 実機確認・調整タスク（残作業）

実機で動かしながら `AutomationEngine.kt` のTODO箇所を修正する。

### 1. 日付入力（ピッカー形式と判明）

**対象**：`AutomationEngine.setDateField()`

現状はテキスト入力を試みているが、ピッカー形式なのでピッカー操作に切り替える。
方針：ピッカーを開き → スクロールで今日の日付に合わせる or「今日」ボタンがあればタップ。

```kotlin
// 実装例（ピッカーのノード構造に合わせて要調整）
val dateField = service.findClickableNodeByText("乗車日")
dateField?.let { service.clickNode(it) }
// ピッカーが開いたら「今日」ボタンか本日の日付セルをタップ
val todayNode = service.findClickableNodeByText("今日")
    ?: service.findClickableNodeByText(LocalDate.now().dayOfMonth.toString())
todayNode?.let { service.clickNode(it) }
```

### 2. 時間選択（ピッカー形式と判明）

**対象**：`AutomationEngine.setTimeField()`

ピッカーを開き「9時」に合わせる。スピナー型ピッカーの場合はスクロール操作が必要。

```kotlin
// 実装例（要調整）
val timeField = service.findClickableNodeByText("時間")
timeField?.let { service.clickNode(it) }
// ピッカーで「9」を選択
val nineNode = service.findClickableNodeByText("9")
nineNode?.let { service.clickNode(it) }
```

### 3. 駅入力（リストから選択と判明）

**対象**：`AutomationEngine.setStationField()`

テキスト入力ではなくリストタップ形式。駅フィールドをタップ → リストから駅名を探してタップ。

```kotlin
// 実装例（要調整）
val departureField = service.findClickableNodeByText("出発駅")
departureField?.let { service.clickNode(it) }
// リストが表示されたら「海老名」を探してタップ
val stationNode = service.findClickableNodeByText("海老名")
stationNode?.let { service.clickNode(it) }
```

### 4. トップ画面ナビゲーション（ボタン名未確認）

**対象**：`AutomationEngine.tryNavigateToReservation()`

現状は「ロマンスカー」「特急」「予約・購入」などを試みている。
実機のトップ画面で実際のボタン名を確認して追記すること。

```kotlin
// 確認後にここに正確なボタン名を追加
val patterns = listOf("ロマンスカー", "特急", "予約・購入")
```

---

## セットアップ手順（初回・端末再起動後）

1. PCから Shizuku を起動：
   ```bash
   adb shell sh /sdcard/Android/data/mew.launcher.shizuku/files/start.sh
   ```
2. アプリを起動 → アクセシビリティ設定を開いて「ロマンスカー自動予約」を有効化
3. 通知権限を付与
4. 「Shizuku権限を要求」ボタンをタップ
5. 「Shizuku疎通テスト」ボタンで `pm clear` が成功するか確認




---

- 対象アプリのパッケージ名:jp.odakyu.emot
- 実行時刻:平日4時半


- 毎日実行するタスクの具体的な画面遷移・操作内容
- OCRで判定するキーワード一覧

- 画面０ 位置情報権限
  - 判定方法：このデバイスの位置情報へのアクセスを「Emot」に許可しますか？
  - 操作：アプリの使用時のみ をタップ
- 画面0.1 初回ログイン画面
  - 判定方法： インストールしていただき、ありがとうございます と表示されている
  - 操作：新規登録・ログインに進むボタンをタップ
    - その後、再ログインのログイン画面以降を実行する
- 画面１ トップ画面
    - 判定方法：保有チケットタブとクーポンタブがあり、Emotロマンスカーパスポートと書いてあるボタンがある
    - チェック：中央部にログインしてくださいと表示されているかどうか
        - されていたら再ログイン手順に進む
- 画面1.1 トップ広告画面
    - 判定方法 アプリ起動後にモーダル画面がある
    - 操作：上部にある黄色い丸に白いバツをタップ
- 画面2 ロマンスカー予約購入画面
    - 判定方法：画面上部に特急ロマンスカー予約・購入と出てる
    - 操作：
        - 以下の項目を入力
            - 乗車日：今日の日付
            - 時間：9時
            - 区間 出発駅：海老名
            - 区間 到着駅：新宿
            - 利用規約に同意：チェック
        - 空席照会へ をタップ
- 画面3  ロマンスカー予約画面
    - 判定：画面上部に空席照会と出ている
    - 操作：さがみ90号 を探してタップ
        - ない場合：次の列車ボタンを探してタップしてこのセクションをやり直す
        - 3回探してない場合：エラー
- 画面４ 座席指定
    - 判定：座席選択と上部にでている
    - 操作：
        - 窓際の指定 セクションで窓側を優先を選択
        - 次へボタンをタップ
- 再ログイン
    - アプリを終了する
    - アプリのストレージデータを削除
    - アプリを起動する
    - 位置情報へのアクセスを許可する
    - 画面がトップ画面か初回画面かで分岐する
      - 画面：初回画面
          - 判定：新規登録・ログインに進むボタン
          - 操作：新規登録・ログインに進むをタップ
          - ログイン画面へ遷移
      - 画面：トップ画面
        - 判定：保有チケットタブ、クーポンタブ、ログインしてくださいの文字
        - 操作：
          - 左上のハンバーガーメニューをタップ
          - アカウント登録・ログインをタップ
      - 画面：アカウント登録・ログイン画面
        - 判定：アカウント登録・ログイン の表示
        - 操作：登録・ログイン ボタンをタップ
        - ログイン画面へ遷移
    - 画面：ログイン画面
        - 判定：ログイン・新規登録と上部に表示
        - 操作：Google・Line アカウントでログイン をタップ
    - 画面：Maas Japanのログイン画面
        - 判定：いずれかのアカウンでログインできますの文字がある
        - 操作：Google をタップ
    - 画面：ログイン画面
        - 判定：アカウント登録・ログインと表示され、利用開始ボタンがある
        - 操作：利用開始ボタンをタップ
    - トップ画面
        - モーダル広告が出てくる場合があり

---

## 未決定・要確認事項

実機で確認してここに追記し、AutomationEngine.kt のTODO箇所を修正する。

### A. 実機確認が必要なUI操作（コード内TODO）

1. **トップ画面→予約画面のボタン名** (`navigateToRomanceCarBooking()`)
   - 現状「ロマンスカー」「特急」「予約・購入」を順番に探している
   - 実機で正確なボタン名を確認して記載する
   - 確認結果：未記入

2. **乗車日ピッカー** (`setDateField()`)
   - 「乗車日」フィールドをタップしたら何が開くか
   - 「今日」ボタンがあるか / 日付数字（「31」など）をタップするか
   - 確認結果：乗車日はデフォルトで今日の日付が入っている
     - タップしたらカレンダー型のピッカーが表示される
     - もし今日の日付が入っていなければ、今日の日付をタップ 設定をタップ

3. **時間ピッカー** (`setTimeField()`)
   - 「時間」フィールドをタップしたら何が開くか（スピナー型か選択リスト型か）
   - 「9」「9時」「09:00」のどのテキストで選択するか
   - 確認結果：Androidの一般的な時計型ピッカーが表示される

4. **駅選択リスト** (`setStationFields()`)
   - 「出発駅」「到着駅」フィールドをタップしたら何が開くか
   - リストに表示される駅名の正確な表記（「海老名」「新宿」でそのまま一致するか）
   - 確認結果：リストが表示される
     - 正確な表記は 海老名・新宿

5. **利用規約同意** (`agreeToTerms()`)
   - チェックボックスかボタンか
   - テキストの正確な表記（「利用規約に同意」か「同意する」か）
   - 確認結果：チェックボックスで表記は 利用規約に同意

6. **広告モーダルの閉じるボタン** (`dismissModalAdIfPresent()`)
   - 黄色い丸の白いバツのcontentDescriptionまたはテキスト
   - 現状「×」「✕」「閉じる」「close」を探しているが実機で確認が必要
   - 確認結果：探して閉じるようにしてほしい

7. **画面3の「次の列車」ボタン名** (`selectSagami90()`)
   - さがみ90号が見つからない場合に押すボタンの正確なテキスト
   - 現状「次の列車」「次へ」を探している
   - 確認結果：次の列車

### B. 未定義の画面フロー

8. **座席指定→次へ の後の画面**
   - `selectWindowSeat()` で「次へ」を押した後に何の画面が出るか未定義
   - 確認画面・支払い確認画面があれば判定方法と操作を追加する必要がある
   - 確認結果：後ほど確認する

9. **Googleアカウント選択画面（再ログイン時）**
   - `performFullLogin()` でGoogleをタップした後、Googleのアカウント選択UIが出る場合がある
   - 複数アカウントがある場合にどのアカウントを選ぶか（メールアドレスで判定？）
   - 確認結果：複数あってアカウント選択ＵＩが出た場合は 2ndlance@gmail.comを選択

