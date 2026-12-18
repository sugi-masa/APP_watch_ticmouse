# TicMouse HID登録拒否問題 引き継ぎ資料

> 2026-12-19 追記　[0.9.12 の実機検証・対処手順](hid-0.9.12.md) に、Bluetooth 内部ログ、再登録、Windows のカーソル移動の結果を記載しました。以下は 0.9.11 時点の記録です。

作成: 2026-12-17 23:20 JST（Muse / セイ）
対象: 他エージェントへの相談・レビュー用

## 1. 一言でいうと

Wear OSスマートウォッチをBluetooth Classic HIDマウスにする自作アプリ「TicMouse」が、
**一度は完全に動作した（カーソル操作成功）のに、その後は `BluetoothHidDevice.registerApp()` が
常に `false` を返し続け、HID登録（時計内で「私はマウスです」と名乗る手続き）ができなくなった**。

唯一の例外は**アンインストール→再インストール直後の1回だけ**で、その1回は登録が通る。
しかし一度登録が落ちると、二度と再登録できない（WearMouseの「1回だけ動いて二度と動かない」
という公開レビューと同型のパターン）。

## 2. 環境

| 項目 | 内容 |
|---|---|
| 時計 | TicWatch Pro 5 Enduro / Wear OS 4.0 / Android 13 (API 33) |
| PC | Windows 11 ノートPC「雅」(LAPTOP-COGT2CLS)。Bluetoothアドレス C8:15:4E:D5:58:55 |
| スマホ | Pixel 9a（時計と通常ペアリング済み） |
| アプリ | TicMouse `com.example.ticmouseproto`、minSdk 30 / targetSdk 33 / compileSdk 35 |
| リポジトリ | GitHub private `sugi-masa/APP_watch_ticmouse`、ブランチ `codex/ticmouse-ppt-presenter` |
| 現在の版 | 0.9.11 / versionCode 32、commit `537cda7`（実機インストール済み、未検証） |
| 開発 | Android Studio（PC上）からワイヤレスデバッグで実機へRun。Logcat監視あり |
| HID実装 | `BluetoothHidDevice.registerApp(sdp, inQos, outQos, executor, callback)`。SDP名 "TicMouse Presenter"、SUBCLASS1_COMBO（キーボード+マウス）、自前レポート記述子 |
| 登録維持 | connectedDevice型フォアグラウンドサービス（HidKeepAliveService）で、Bluetooth設定画面を開いても登録が落ちないようにしている |

重要な前提:
- Windowsの「デバイスを追加」一覧にTicWatchは出てこない。**ペアリングは必ず時計側からPCを探して開始**する。
- Wear OSはアプリからの検出可能化（ACTION_REQUEST_DISCOVERABLE）を拒否する。そのため
  「HID登録を維持したまま時計のBluetooth設定を開いてペアリング」という手順が必須。
- 時計のBluetooth設定でPCが「接続できない」表示になるのは音声系プロファイル側の表示で、
  HID接続の成否とは別物（成功時もこの表示は出ていた）。

## 3. 経緯（2026-12-17、すべてJST）

### 成功まで
- 01:43 両側ペアリング削除後、0.9.4で「HID接続」を押すと「HID切断 接続中」がループ。
  通知は出ず、時計側にPCのボンドが残っている様子だった。
- 診断ログ入り0.9.5を実機へ。Logcatで判明:
  - フォアグラウンドサービスは起動している
  - HID登録は成立（`appStatus registered=true`。初回 `registerApp accepted=false` の直後に成立）
  - ボタン押下でボンド済みPCへ `connect accepted=true` → `connState=1`（接続中）→ 約3〜5秒で
    `connState=0`（切断）。`connState=2`（接続済み）にはならない
- ボタンを押さず、登録・サービス維持のまま時計Bluetooth設定からPCを再ペアリングしたところ、
  **02:17:48 に `connState=2`（HID接続成立）**、02:20 ユーザーがカーソル操作成功を確認し
  「完成した」と宣言。0.9.1〜0.9.5を1コミット `636712e` でプッシュ。

### 故障発生
- その後、複数PC切り替え＋Wear OSタイルを追加した0.9.6を実装・実機インストール（`07bf88b`）。
- 09:22「登録要求が拒否された」と報告。以後ずっと `registerApp` が `false`。
  PC切替も機能せず、現在接続中PCも分からないという報告もあった（UI側の問題は後述の0.9.7で対処）。

### 対策の履歴（すべて実機で効果なしを確認済み）
| 版 | 内容 | 結果 |
|---|---|---|
| 0.9.7 `03ae357` | 登録拒否時にunregister→最大3回再試行。PC一覧に現在PC表示追加 | 再試行タイマーが発火していなかった（下記バグ） |
| 0.9.8 `055d761` | 再試行を `View.postDelayed` からメインLooperのHandlerへ（MouseViewはウィンドウ未接続のためViewのpostDelayedは発火しない） | 再試行は走るが全attempt `false` |
| 0.9.9 `e0116a3` | unregister結果をログ、2回目以降プロキシを閉じて取り直し、再試行5回・1.5秒間隔 | 全attempt `false`、`unregisterApp accepted=false` |
| 0.9.10-diag (vc29) | 成功した0.9.5の中身そのまま（タイルなし・compileSdk 34・依存なし・useAndroidX=false） | **これも `false`** → ビルド構成・AndroidX・タイルは無関係と確定 |
| 0.9.9復帰 (vc30) `162e193` | 診断版の上に入るようversionCodeだけ上げて復帰 | 拒否のまま |
| 0.9.10 (vc31) | 登録が落ちたらunregister＋プロキシ閉鎖＋状態全リセットして自動再登録（FGS維持）。再試行0.5〜8秒バックオフ最大8回。登録時にプロセス重要度をログ | 拒否のまま。**importance=100**（前面判定クリア）を確認 |
| 0.9.11 (vc32) `537cda7` | QoSをnullからbest-effort設定（SERVICE_BEST_EFFORT, 800, 9, 0, 11250, 11250）に変更 | 実機インストール済み、**未検証**（次回ここから） |

### アプリ以外で試して効果がなかったもの
- アプリ再起動、再タップ
- **強制停止**→再起動（プロセス側の状態残留説を否定）
- **時計の再起動**
- 時計Bluetooth OFF→ON
- PC側Bluetooth OFF（PCの自動接続が登録を塞ぐ説を否定）
- 両側ペアリング削除→再ペアリング（時計側ボンド削除が効かず `bondedPc=雅` が残り続ける。
  成功した夜も同じ現象だった）
- 「近くのデバイス」権限の確認（許可表示）＋ **OFF→ON切り替え**（app-opリセット狙い）
- 他のマウス系アプリは入っていないはず（ユーザー申告）

### 唯一効いたもの
- **アンインストール→再インストール**（22:27、0.9.9をStudioから再インストール、権限はまっさら）
  - 22:33 登録が通り、ボンド済みPCへの接続要求→切断（`connState=0`）という
    「成功前夜と同じ状態」に戻った
  - しかし再ペアリングしても `connState=2` にはならず、
  - 22:49「＋新しいPCとペアリング」経由で登録し直そうとしたら**再び登録拒否**に戻った
  - つまり「再インストール直後の1回だけ登録が通る」

## 4. 確定している事実（ログ証拠あり）

1. 故障期間中、`registerApp` は全attempt `false`、`unregisterApp` も `false`。
2. フォアグラウンドサービスは正常起動し、通知「TicMouse HID登録中」も出ている（昇格正常）。
3. HIDプロファイルプロキシ自体は接続できる（`BluetoothHidDevice: Proxy object connected`）。
4. 登録試行時のプロセス重要度は **100**（IMPORTANCE_FOREGROUND）。前面判定（200超で拒否）はクリア。
5. Logcatフィルタは `tag:TicMouseHID | tag:HidDeviceService | tag:BluetoothHidDevice` で正しく設定済み。
   それでもシステム側 `HidDeviceService` の警告（"another app is registered" /
   "not foreground"）は**一切出ていない**。
6. 成功版0.9.5と現行版で、登録経路（SDP・コールバック・registerApp呼び出し）は同一。
   0.9.5の中身そのままの診断版でも拒否されるため、アプリのコード/ビルド構成は原因ではない。
7. 「近くのデバイス」権限は許可表示。OFF→ONしても変わらない。
8. 時計側のボンド削除が効かず、PCのボンドが残り続ける（成功時も同じだったので、これ自体は
   故障の直接原因ではない可能性が高い）。

## 5. 調査で分かったこと（AOSP HidDeviceService、2026-12-17調査）

`HidDeviceService.registerApp()` が `false` を返す条件は以下の4つのみ:
- (a) バインダ取得失敗: 非アクティブユーザー / サービス利用不可 /
  `BLUETOOTH_CONNECT` のソフト拒否・app-op無視（この場合registerもunregisterも両方falseで、
  例外も警告ログも出ない）
- (b) 他アプリ登録中（`mUserUid != 0`、同一UIDの例外なし）。警告ログ
  "registerApp(): failed because another app is registered" が出る
- (c) UID重要度 > 200（前面でない）。警告ログ "failed because the app is not foreground" が出る。
  重要度リスナーが自動解除もする
- (d) ネイティブ側 registerApp の失敗

その他の知見:
- `mUserUid` はネイティブ呼び出し**前**にセットされ、ネイティブがfalseでも、
  `onAppStatusChanged(false)` でもクリアされない（クリアされるのはコールバックのみ）。
  つまり一度ネイティブ失敗すると、以降の再試行は全部「他アプリ登録中」として弾かれる楔になる。
  ただしその場合は (b) の警告ログが出るはずで、今回は出ていない。
- `unregisterApp()` はUID一致時にネイティブ呼び出し前に `mUserUid` をクリアするので、
  falseを返しても楔を壊せる場合がある。今回はunregisterもfalse。
- **接続中ホスト／ボンドの存在は登録を塞がない**（当初の「PC自動接続が塞いでいる」説は誤りだった）。
- QoS nullは許可される。`BLUETOOTH_ADVERTISE` は登録に不要。
- 記述子が不正/2048バイト超の場合は同期falseではなく非同期の `onAppStatusChanged(false)` になる。
- システム側Logcatタグは `HidDeviceService`（`HidDevService` ではない。当初間違えて
  フィルタしていたため「システム側ログが出ない」と誤認した期間がある）。
- `dumpsys bluetooth_manager` では登録保持アプリ名は分からない見込み
  （HidDeviceServiceにdump()がなく、getUserAppNameはhidden）。

類似事例:
- WearMouse（同種の商用アプリ）Playレビューに「1回だけ動いて二度と動かない」
  「再インストールで1回だけ直ってまた駄目」が複数。GitHub issue #25（Wear OS 4）でも
  1回動いて再インストールでも直らない報告。
- 日本語Zenn記事: Bluetooth設定画面を開くとHID Hostに切り替わって登録が落ち、
  直後のregisterAppは失敗する。再試行バックオフ0.5〜8秒が必要。
  記述子変更＋WindowsのSDPキャッシュ問題では両側削除→再ペアリングが必要。
- 2つ目のアプリの登録は単に失敗する、という報告。Kontrollerは古いペアリング削除と
  OEMによるプロファイル無効化に言及。
- 症状完全一致で原因確定した事例は国内外で見つからなかった。

未確認事項:
- MobvoiのAndroid 13実装がAOSPと同一か（ログ文言含む）
- Wear OSでBluetoothキャッシュ消去／ネットワークリセットが工場出荷リセットなしにできるか
- Mobvoi側にHID登録を掴むシステムコンポーネントがいるか

## 6. 現在の仮説（優先順）

警告ログなし＋register/unregister両false＋importance=100＋権限許可表示、という組み合わせから:

1. **app-op無視／サービス利用不可（上記(a)）**: 権限表示は許可でも裏側がズレている。
   ただし権限OFF→ONでも直らなかった。再インストールで1回だけ通ることとは整合する
   （UIDが新しくなるため）。
2. **ネイティブ失敗（上記(d)）＋楔**: ただし警告ログが出ていない点と合わない
   （Mobvoi実装でログが出ない可能性は残る）。
3. **他アプリ／システムコンポーネントの占有（上記(b)）**: 警告ログが出ていない点と合わない。
   他マウス系アプリはないはずだが未検証。
4. HIDプロファイル自体がファームウェアで無効化／利用不可になっている。

なお「成功→アプリ更新を境に壊れた」という時系列だが、0.9.5中身の診断版でも壊れているため、
更新そのものより「HID接続が一度成立したこと」か「その後の何らかのシステム状態変化」が境目とみられる。

## 7. 次にやること（未実施）

1. **0.9.11（QoS版）で「HID接続」を押して登録可否を確認** ← 直近の次手
2. 駄目なら、アンインストール→再インストール直後の「1回だけ登録が通る窓」で、
   登録を一切落とさず（Bluetooth設定を開く回数を最小化し）一気にペアリング→接続まで持っていく運用を試す
3. 別applicationIdのクローン／別HIDアプリで登録できるか試し、アプリ固有状態かシステム状態かを分ける
   （要ユーザー合意）
4. Windows側で時計のプロパティ「サービス」タブにHID項目があるか確認
   （Windowsが「HIDサービスなし」でキャッシュしている可能性の判定。未実施）
5. 最後の手段: Bluetoothシステムデータ消去／ネットワークリセット／工場出荷リセット。
   **全ペアリング（スマホ含む）と時計内アプリ・文字盤・タイルが消える**ため、
   ユーザーの明示合意なしに実施しないこと。現時点で合意なし。

## 8. コード側の現状メモ

- `MouseView.java`（約1348行）がHIDまわりの中心。診断ログタグ `TicMouseHID`。
  ボタン状態・ボンド一覧・登録/接続イベント・重要度をログ出力する。
- 登録が落ちたら自動で状態リセット→再登録する（0.9.10）。FGSは維持。
- PC切替パネル: ボンド済みPC一覧（最大3件表示）、現在PC表示、接続中マーク、
  「＋新しいPCとペアリング」で登録維持のままBluetooth設定へ。
  ただし実機でのPC切替・タイル追加・タイル表示更新は**未検証**。
- タイル: `TicMouseTileService`（接続中/前回PC表示、タップで起動）。アイコンは設定歯車の流用。
- 手組みビルドスクリプト `build-apk.sh` はタイル依存（tiles/protolayout/guava）を
  含まないため現行版はビルドできない見込み。Android Studio/Gradleが正規のビルド経路。
- READMEは旧版のまま未更新。

## 9. 相談したいこと

- 警告ログなしでregister/unregister両falseになる原因として、上記以外に考えられるものはあるか
- 再インストールで1回だけ通る現象の説明として最も妥当なものは何か
- 工場出荷リセットなしにシステム側の楔を壊す方法はあるか
  （adb経由の `cmd appops`、`dumpsys`、Bluetoothサービス再起動など）
- Classic HIDを諦めてBLE HID（HoG）に移行すべきか、その場合のWear OS 4での実現性

---
補足: 調査の生レポートは `~/workspace/research_notes/bluetooth-hid-registerapp-false-20261217-1316/report.md`。
時計のLogcatタイムスタンプは実時刻より進んで見えることがある（例: 25:05表示）ため、
絶対時刻ではなく順序として読むこと。
