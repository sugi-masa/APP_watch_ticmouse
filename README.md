# TicMouse 0.9.12

Wear OS の丸型画面をタッチパッドとして使い、Windows のマウスや PowerPoint を Bluetooth Classic HID で操作します。

- `com.example.ticmouseproto` / versionCode 33
- minSdk 30 / targetSdk 33 / compileSdk 35
- [HID 登録・接続の切り分けと検証手順](docs/hid-0.9.12.md)
- [0.9.11 までの調査記録](docs/ticmouse-hid-registration-issue.md)

## 操作と接続

1. 歯車 → **HID接続** をタップし、付近のデバイスを許可します。時計に「HID登録済み」と出るまで待ちます。
2. 歯車 → **PC切替** でペアリング済みの PC を選択します。初回は Windows の Bluetooth 設定を開き、**＋ PC追加** から時計の Bluetooth 設定で PC を探します。両方に表示された番号を照合します。
3. 時計に戻り、接続先名と「HID接続済み」を確認します。ペアリングのみ完了した場合は **PC切替** から目的の PC を選んでください。
4. **HID切断** で PC との通信を切ります。登録も終了する場合は続けて **HID停止** を押します。

- 画面上で指を滑らせると PC のポインターが動きます。右向きのスワイプもパッド操作です。
- パッドの左側をダブルタップすると左クリック、右側をダブルタップすると右クリックになります。
- 時計の竜頭を回すと縦にスクロールします。竜頭を押すと Wear OS のホームに戻ります。

## Windows版PowerPointで使う

- 「設定」のモードボタンで「PPT」に切り替えます。左側のダブルタップで次に進み、右側のダブルタップで戻ります。
- 「設定 → PPT操作」で、現在のスライドからの開始、黒画面切替、発表終了を操作できます。
- スライドショー中に「設定 → PPT操作 → ポインター → レーザー」でレーザーポインターを有効にします。「矢印」で通常のポインターに戻ります。

## ビルド

Android Studio でこのフォルダを開きます。JDK 17 または 21、Android SDK Platform 35、AGP 8.6.1、Gradle 8.7 を使います。AndroidX Wear Tiles、ProtoLayout、Guava は Gradle で解決します。

`gradle/wrapper/gradle-wrapper.jar` がないチェックアウトでは、インストール済みの Gradle 8.7 で `gradle wrapper --gradle-version 8.7` を実行します。

```powershell
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:assembleDebugAndroidTest :app:lintDebug
```

出力は `app/build/outputs/apk/debug/app-debug.apk` です。Bash では `bash build-apk.sh` でも同じ APK を作成し、従来の `app/build-output/ticmouse-proto.apk` にもコピーします。旧手組みビルドとは署名鍵が異なる場合があります。上書きに失敗したら元の署名鍵を確認してください。

## 主な実装

- `HidSession` と `HidRegistration` が時計側の登録を管理し、`HidConnectionAttempt` が PC との接続を確認します。
- `HidKeepAliveService` が登録中に常駐します。`MainActivity` と `TicMouseTileService` は同じセッションを参照します。
- `PresenterView` が各画面と竜頭、`TrackpadView` がパッドの描画とジェスチャー、`HidReports` が入力データを担当します。
