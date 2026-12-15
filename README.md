# TicMouse プロトタイプ 0.3

Wear OS 向けマウスアプリ「TicMouse」の UI プロトタイプ。
デザインは C案ハイブリッド（中央レバー＋外周リング）のレイアウト 0.3／グラファイト基調の計器デザイン。

- パッケージ: `com.example.ticmouseproto`
- versionCode 3 / versionName `0.3-prototype`
- minSdk 30 / targetSdk 33 / compileSdk 34
- 時計全体をタッチパッドとして使い、設定でマウスと PowerPoint のモードを切り替えます。

## Android Studio で開く（android-studio ブランチ）

1. Android Studio で **Open** → このフォルダを選択
2. Gradle Sync が始まる（AGP 8.5.2 / Gradle 8.7、依存ライブラリなし＝Android フレームワークのみ）
3. そのまま Wear OS エミュレータ／実機へ Run できる構成

プロジェクト構成:

```
settings.gradle / build.gradle        ルート設定（プラグイン版数）
app/build.gradle                      namespace・SDK・バージョン定義
app/src/main/AndroidManifest.xml      権限と Activity（package 属性等は build.gradle 側へ移行済み）
app/src/main/java/com/example/ticmouseproto/
    MouseView.java                    描画＋タッチ処理＋HID登録テスト（本体）
    MainActivity.java                 Activity（View を全画面表示）
gradle/wrapper/gradle-wrapper.properties  Gradle 8.7 を指定
gradlew / gradlew.bat                 起動スクリプト
docs/design-c.md                      C案の設計書
build-apk.sh                          従来の手組みビルド（Gradle なし版・参考用に残置）
```

注意:

- `gradle/wrapper/gradle-wrapper.jar` は、アップロード手段がテキストのみ対応のため GitHub には含めていない。
  初回 Sync でラッパー不足の警告が出た場合は、Android Studio の案内に従うか、ターミナルで
  `gradle wrapper --gradle-version 8.7` を実行すると生成される。
- このブランチの Gradle ビルド検証は Muse 側の環境権限（Direct network protocols の other_tcp = Deny で
  Gradle デーモンのローカル通信が遮断される）により未実施。プロジェクト構成は標準形式で作成している。

## 操作と接続

- 画面上で指を滑らせると PC のポインターが動きます。右向きのスワイプもパッド操作です。
- パッドの左側をダブルタップすると左クリック、右側をダブルタップすると右クリックになります。
- 時計の竜頭を回すと縦にスクロールします。竜頭を押すと Wear OS のホームに戻ります。
- 下部の「設定 → HID接続」でペアリングを開始します。時計側で検出を許可し、Windows の「設定 → Bluetoothとデバイス → デバイスの追加 → Bluetooth」から時計を追加します。

## Windows版PowerPointで使う

- 「設定」のモードボタンで「PPT」に切り替えます。左側のダブルタップで次に進み、右側のダブルタップで戻ります。
- 「設定 → PPT操作」で、現在のスライドからの開始、黒画面切替、発表終了を操作できます。
- スライドショー中に「設定 → PPT操作 → ポインター → レーザー」でレーザーポインターを有効にします。「矢印」で通常のポインターに戻ります。

## 従来方式でのビルド（参考）

Gradle を使わない手組みビルドも残してある（JDK 17 + Android SDK 34、デバッグ署名）。

```
./build-apk.sh   # ticmouse-proto.apk が生成される
```

## 実機へのインストール（無線 ADB の例）

1. 時計：設定 → システム → デバイス情報 → ビルド番号を7回タップ → 開発者オプションで ADB デバッグ／ワイヤレスデバッグ ON
2. スマホと時計を同じネットワークに接続（時計は 2.4GHz 帯のみ対応）
3. Wear Installer 2 等で APK を送信

## 既知の未検証事項

- TicWatch Pro 5 Enduro（Wear OS 4.0）で Bluetooth HID 登録が通るか
- 実機での描画・タッチ感度（数値はすべて仮置き）
