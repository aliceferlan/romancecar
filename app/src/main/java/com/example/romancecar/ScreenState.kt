package com.example.romancecar

fun ScreenState.displayName(): String = when (this) {
    ScreenState.TOP_MODAL_AD -> "広告モーダル"
    ScreenState.TOP_LOGGED_IN -> "トップ（ログイン済み）"
    ScreenState.TOP_LOGIN_REQUIRED -> "ログイン要求画面"
    ScreenState.ROMANCE_CAR_BOOKING -> "ロマンスカー予約・購入"
    ScreenState.SEAT_SEARCH_RESULT -> "空席照会"
    ScreenState.SEAT_SELECTION -> "座席選択"
    ScreenState.LOGIN_INITIAL -> "初回ログイン画面"
    ScreenState.ACCOUNT_REGISTER_LOGIN -> "アカウント登録・ログイン画面"
    ScreenState.LOGIN_PAGE -> "ログイン画面"
    ScreenState.MAAS_LOGIN -> "MaaS Japan ログイン"
    ScreenState.LOGIN_CONFIRM -> "利用開始確認"
    ScreenState.UNKNOWN -> "不明な画面"
}

enum class ScreenState {
    TOP_MODAL_AD,         // 画面1.1: 起動直後のモーダル広告
    TOP_LOGGED_IN,        // 画面1: ログイン済みトップ
    TOP_LOGIN_REQUIRED,   // 画面1: ログイン要求
    ROMANCE_CAR_BOOKING,  // 画面2: 特急ロマンスカー予約・購入
    SEAT_SEARCH_RESULT,   // 画面3: 空席照会
    SEAT_SELECTION,       // 画面4: 座席選択
    LOGIN_INITIAL,           // 再ログイン: 新規登録・ログインに進む
    ACCOUNT_REGISTER_LOGIN,  // 再ログイン: アカウント登録・ログイン画面（登録・ログインボタン）
    LOGIN_PAGE,              // 再ログイン: ログイン・新規登録
    MAAS_LOGIN,              // 再ログイン: MaaS Japan アカウント選択
    LOGIN_CONFIRM,           // 再ログイン: 利用開始確認
    UNKNOWN;

    companion object {
        fun detect(screenText: String): ScreenState = when {
            screenText.contains("いずれかのアカウントでログイン") -> MAAS_LOGIN
            // 「利用開始」ありが利用開始確認画面、なしがアカウント登録・ログイン画面
            screenText.contains("アカウント登録・ログイン") && screenText.contains("利用開始") -> LOGIN_CONFIRM
            screenText.contains("アカウント登録・ログイン") -> ACCOUNT_REGISTER_LOGIN
            screenText.contains("ログイン・新規登録") -> LOGIN_PAGE
            screenText.contains("新規登録・ログインに進む") ||
            screenText.contains("インストールしていただき、ありがとうございます") -> LOGIN_INITIAL
            screenText.contains("特急ロマンスカー予約・購入") -> ROMANCE_CAR_BOOKING
            screenText.contains("座席選択") -> SEAT_SELECTION
            screenText.contains("空席照会") -> SEAT_SEARCH_RESULT
            screenText.contains("ログインしてください") -> TOP_LOGIN_REQUIRED
            screenText.contains("保有チケット") || screenText.contains("Emotロマンスカーパスポート") -> TOP_LOGGED_IN
            else -> UNKNOWN
        }
    }
}