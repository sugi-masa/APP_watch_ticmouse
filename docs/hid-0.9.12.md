# TicMouse 0.9.12 で HID 登録拒否をどう解決したか

**時計の Bluetooth を完全に停止してから再開し、アプリは登録成功の通知を待つように変更しました。** これで、同じ時計で再インストールを繰り返さずに停止・再登録でき、Windows でカーソルが動きました。

接続する人は [使い方](#使い方)、再発時は [ログの取得](#ログの取得) から確認できます。

## 何が起きていたか

Windows が時計の HID サービスを検出していても、時計内で TicMouse が操作できる状態とは限りません。今回の検証では、次の3段階を分けて確認しました。

| 段階 | 確認すること | 今回の対処 |
|---|---|---|
| 時計の Bluetooth 内部 | 登録済みと解除処理中の警告が同時に続くか | 時計の Bluetooth を完全に停止して再開。スマホや PC のペアリングは維持 |
| TicMouse の HID 登録 | 同じ試行の `onAppStatusChanged` に成功通知が来るか | `registerApp()` が false でも即解除せず、最大2.5秒待つ。成功したら再試行を取り消す |
| Windows への接続 | 選んだ PC の HID 接続が成立して入力が届くか | PC 名と接続状態を表示。切断が進まなければ5秒後に1回再要求し、切断を確認してから次の PC に接続 |

## 修正の決め手となった実機ログ

時計の Bluetooth 再起動後、0.9.11 で観測した1回の登録処理と、0.9.12 の初回処理を比較しました。時刻はそれぞれの `registerApp` の戻りを基準にしています。

| 経過 | 0.9.11 | 0.9.12 |
|---|---|---|
| 0 ms | `registerApp accepted=false` | `registerApp accepted=false` |
| 4 ms | `unregisterApp accepted=true`。すでに解除を要求 | `appStatus registered=true`。登録を維持 |
| 34 ms | `appStatus registered=true`。解除要求の後に成功通知が到着 | PC 接続待ちを継続 |

旧版は成功通知を受けても、予約済みの再試行が走っていました。修正版の [HidRegistration](../app/src/main/java/com/example/ticmouseproto/HidRegistration.java) は試行ごとに番号を付け、[HidSession](../app/src/main/java/com/example/ticmouseproto/HidSession.java) は現在の試行の通知だけを処理します。初めに時計側で解除が停滞した直接の原因までは特定できていません。

今回のアプリ入れ替えは **旧 APK と新 APK の署名が異なったため** です。通常の接続や復旧でアンインストールする必要はありません。

[0.9.11 までの記録](ticmouse-hid-registration-issue.md)には TicWatch Pro 5 Enduro でポインターが動いた実績と、その後の登録拒否が残っています。0.9.12 は同じアプリ ID と Classic HID の記述子を使います。以下は実機での切り分け結果です。

## 2026-12-19 の実機検証

TicWatch Pro 5 Enduro（API 33）と Windows で検証しました。ペアリングは削除していません。

1. **登録が残っていた状態**　0.9.11 の権限と AppOps は許可でした。Bluetooth プロセスの `bt_btif` に、9回の `register_app: application already registered` と8回の `unregister_app: BT-HD deregistering in progress` を確認しました。従来のログ抽出条件ではこのタグが漏れていました。Windows にはこの時点で既に HID サービスが見えていました。
2. **解除と成功通知の競合**　時計の Bluetooth をオフにし、OFF とプロセス終了を確認してからオンにしました。0.9.11 では `accepted=false` の直後に解除を要求し、その後で登録成功通知が届きました。最後の要求では24ミリ秒後に成功しました。初期の解除停滞がこの競合だけで発生したかは未確定です。
3. **修正の確認**　署名鍵が異なるため本人の合意で TicMouse だけを入れ替えました。0.9.12 は停止を挟んで3回連続で登録できました。3回とも戻り値は false で、4〜7ミリ秒後の成功通知を採用しました。端末の初期化は不要でした。
4. **入力確認**　ペアリング済み PC は2台あり、旧記録の PC 名と作業中の PC は別の Bluetooth アドレスでした。1台目は約22秒で接続し、切断の再要求後に2台目に切り替えられました。Windows の HidBth・kbdhid・mouhid は正常で、時計上のスワイプに対して Windows のカーソルは右75、左74ピクセル移動しました。
5. **最終版の上書き確認**　同じ署名で更新し、再登録と接続に成功しました。切断待ちが続いたときに5秒後の自動再要求が実行され、約70ミリ秒後に切断を確認しました。同じ PC への再接続は約0.7秒で完了しました。
6. **再発時**　まず下記スクリプトで時刻を合わせて記録します。登録済みと解除中の両方が同じ試行で続く場合は、TicMouse を停止し、スマホなどの一時切断が可能な時に時計の Bluetooth をオフにします。完全に停止して数秒待ち、オンに戻してから HID 接続を1回だけ試します。通常の切替で毎回行う必要はありません。

[AOSP の Bluetooth ネイティブ実装](https://android.googlesource.com/platform/packages/modules/Bluetooth/%2B/db88f358a32fc583ee907eea9d8b87d738badb63/system/btif/src/btif_hd.cc) では、登録済みフラグと解除処理中フラグが別々に扱われます。時計で測定したのは警告ログとアプリのコールバックです。

## 使い方

1. Windows で Bluetooth 設定を開きます。時計の歯車から **HID接続** を1回押します。すでに登録済みなら停止せず次へ進みます。
2. **HID登録済み** が出たら **PC切替** へ進み、登録済み PC を選びます。ペアリングしていない PC は **＋ PC追加** から時計の Bluetooth 設定で探します。時計から検索を始め、表示された番号を両方で確認します。時計を Windows の検索結果に出す許可は求めません。
3. 時計で TicMouse に戻り、PC 名と **HID接続済み** を確認します。時計の Bluetooth 設定や Windows 側の「接続済み」だけでは判定できません。パッドでカーソルを動かして確認します。
4. PC を替える場合は **PC切替** を開き、必要に応じて竜頭で一覧をスクロールします。ペアリング済みで機器種別がコンピューターのものと、現在の接続先を表示します。スマホへの接続要求は自動送信しません。機器種別が不明の PC は一覧に出ない場合があります。
5. **HID切断** では PC との接続だけが切れます。使い終えたら **HID停止** で常駐も終了できます。登録・再試行中も停止できます。

## ログの取得

Windows PowerShell でリポジトリのルートから実行します。時計のワイヤレスデバッグ用のペア設定は、Bluetooth のペアリングと独立しています。ADB の接続用ポートとペア設定用ポートを区別します。ペア設定コードは手元の PC に入力します。

```powershell
.\tools\Get-TicWatchHidLog.ps1
# 接続中の時計で、すでに現象が出ている場合
.\tools\Get-TicWatchHidLog.ps1 -Snapshot
# 同じタイミングで Windows から時計の Classic HID サービスを照会
.\tools\Check-TicWatchHid.ps1
```

時計が複数ある場合は、1つ目のスクリプトに `-Serial` と `adb devices` に表示される対象の ID を渡します。スクリプトは時計の機種フラグを確認します。Logcat は消去せず、直近 8,000 行から関連行を抽出します。以前の試行も含むため、ログ冒頭の開始時刻とアプリの token、プロセス ID で照合します。保存先は Git 対象外の `tools/TicWatch-Logs` です。アドレス等の一部はマスクしますが、共有前に機器名などが残っていないか確認してください。

## 結果の読み方

| 観測 | 判断と次の確認 |
|---|---|
| `granted=false` | 時計の設定から付近のデバイスを許可します。 |
| `granted=true` でも `op=1` / `op=2`、または AppOps が ignore / deny | OS の操作制限を確認します。アプリは「Bluetooth制限中」と表示し、再試行を停止します。端末の設定は自動変更しません。 |
| `registerApp accepted=false` | 同じ token の `appStatus registered=true` が後から来るか確認します。同期戻り値だけでは確定しません。 |
| `登録要求拒否` が続く | 同時登録中のアプリ、Bluetooth サービスの警告、UID、ユーザー、プロセス重要度を確認します。他の HID アプリがあればそのアプリから停止します。ログが出ないだけでは OEM 側の原因を特定できません。 |
| `registered=true` かつ `Live HID (0x1124): FOUND` | 時計が Classic HID を公開しています。Windows 側の HidBth ドライバー、入力デバイス、時計の接続結果へ進みます。 |
| `NO_RECORD` かつ L2CAP が `FOUND` | 時計は応答していますが、その瞬間の問い合わせでは HID が見つかりません。時計側の登録が維持されているか確認します。両方失敗なら判定保留です。 |
| `connState=1` の後に `0` | 接続中から切断に戻っています。PC の選択と両側のペアリング状態を確認します。登録を維持したまま調べられます。 |
| `connState=2` またはプロファイル照会で接続確認 | マウス移動、左右のダブルタップ、竜頭、PPT のスライド移動を試します。 |

## 修正と検証範囲

- 登録を画面から分離し、常駐サービスの昇格後に開始します。通知・タイル・画面の再生成でセッションを共有します。Android の [BluetoothHidDevice](https://developer.android.com/reference/android/bluetooth/BluetoothHidDevice) と [コールバック](https://developer.android.com/reference/android/bluetooth/BluetoothHidDevice.Callback) に従い、登録の成立と PC 接続を別々に判定します。
- 0.9.11 の QoS を初回に、0.9.5 の既定値を再試行で使います。要求拒否時は 2.5 秒、受理時は 7 秒待ちます。各試行でプロキシを取り直し、拒否が続く場合は2回目の後に一度解除も試します。停止時にも登録要求済みなら解除します。
- 再試行の間隔は 0.5、1、2、4、8 秒です。短時間で登録解除を繰り返しても通算6回で終了し、30秒安定すると回数をリセットします。古いコールバックは無視します。
- 別 PC の選択時は元の PC の切断を最大10秒確認します。5秒経っても切断が完了しないときは1回だけ再要求します。次の PC への接続は通常15秒、接続処理が続いている場合は最大30秒待ちます。切替中は入力を送信しません。切断に失敗した場合は元の接続を確認してから再操作してください。
- Wear OS 丸型エミュレーター（API 37）で登録、明示停止、再登録、Bluetooth 設定への往復、AppOps 拒否と復帰を検証しました。自動テストは登録の状態遷移、接続待ち、レポート、パッド・PPT・竜頭の入力、タイル生成を対象とします。実機タイルの表示更新、実際の PowerPoint スライド操作、長時間利用後の再発は未検証です。

## 未確定の点

再インストール直後だけ通った経緯は、アプリ単位の制限や Bluetooth サービス内の登録状態の変化でも説明できます。どちらも未確定です。[AOSP のサービス実装](https://android.googlesource.com/platform/packages/apps/Bluetooth/%2B/refs/heads/master/src/com/android/bluetooth/hid/HidDeviceService.java) は調査の参考です。時計の実装や出力するログは異なる場合があります。

アプリからの再インストール、別 ID のアプリ投入、ペアリング削除、Bluetooth データ消去、ネットワークや時計の初期化は行いません。BLE HID に移行する場合は時計側の GATT サーバー、広告、暗号化、Windows が再接続できるかの検証が必要です。今回は動作実績のある Classic HID を継続します。
