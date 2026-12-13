# SecondScreen-Next

![SecondScreen-Next](docs/banner.png)

SecondScreen-Next is a fork of [farmerbb/SecondScreen](https://github.com/farmerbb/SecondScreen) (Apache License 2.0), with extra features for TV / mirror setups. The application ID is changed to `com.kabukabu.secondscreen`, so it can be installed alongside the original.

SecondScreen is an application designed for power users that frequently connect their Android devices to external displays. It works with your existing screen mirroring solution to give you the best experience possible. With SecondScreen, you can change your device's resolution and density to fit your TV or monitor, enable always-on desktop mode in Chrome, and even turn your device's backlight off, among several other features.

* **This app REQUIRES elevated permissions, granted via root access, Shizuku, or adb shell commands. The app will do nothing if you do not have a rooted device, Shizuku, or access to adb.**
* **This app is ONLY for devices with AOSP / Google experience ROMs. It is not guaranteed to function properly on devices with manufacturer-skinned ROMs.**
* **This app does not provide screen mirroring capabilities on its own. Screen mirroring may require either an MHL/SlimPort adapter or a wireless solution such as Miracast or Chromecast.**
* **A Bluetooth keyboard and mouse is strongly recommended as the app can make UI elements smaller and harder to press on the device itself.**

## Added in this fork

* Japanese localization
* Dark theme (system / light / dark, selectable in Settings)
* Fully automatic switching: load the auto-start profile on display connect and turn it off on disconnect, without confirmation dialogs
* Automatic keyboard (IME) switching while a display is connected, restored on disconnect (via Shizuku when available, root otherwise)
* Automatic default-launcher switching while a display is connected, restored on disconnect (via Shizuku when available, root otherwise)
* "Black screen" mode: powers off the built-in panel through `/sys/class/backlight/*/bl_power` (root required) while mirroring continues. Toggle from the notification action or the Quick Settings tile; optionally enabled automatically on connect and always restored on disconnect.
* Per-display profile assignment, auto-launch an app on the external display, touch guard + failsafe timer for black panel mode, input optimization (hide virtual keyboard with hardware keyboard, pointer speed), and an optional 80% charge limit while connected (root, device-dependent)

## Features

* Easily change resolution and density (DPI) - take full advantage of the resolution of your external display, and show the Android tablet interface if you're using a phone
* Simple profile-based interface - easy to enable/disable different profiles for different types of displays
* Many configurable options, including:
    * Automatically enable Bluetooth and Wi-Fi - quickly connect a keyboard, mouse, and/or game controller
    * Automatically enable Daydreams
    * Lock screen orientation to landscape
    * Show desktop sites in Chrome by default - browse the real Web, on your TV!
    * Overscan support for older TVs (Android 4.3+)
    * System-wide immersive mode (Android 5.0+)
    * Disable device backlight and vibration - save battery while your device is connected (not compatible with all devices)
* Full integration with Tasker
* Load profiles automatically when a display is connected
* Quick Actions - quickly and easily run SecondScreen features without creating or editing profiles
* Homescreen shortcuts - launch a profile with one tap, without entering the app

## Download

APKs are available from [Releases](https://github.com/kabukabu-a11y/SecondScreen/releases).

## Explanation of permissions

* root access, Shizuku, or adb shell commands required to change resolution/DPI, disable backlight/vibration, enable desktop-only mode in Chrome, switch the default keyboard/launcher, and power off the panel in black screen mode
* "connect and disconnect from Wi-Fi", "view Wi-Fi connections" - required for profiles to enable Wi-Fi
* "access Bluetooth settings", "pair with Bluetooth devices" - required for profiles to enable Bluetooth
* "close other apps" - required to refresh the user interface after a resolution/DPI change. Ensure all data is saved before launching a profile.
* "run at startup" - required to show SecondScreen profile notification after a (soft/hard) reboot
* "modify system settings" - required for profiles to lock rotation and set brightness

## Translation credits

* Braden Farmer (English)
* César Parga, Adrian Brown (Spanish)
* Christophe Romana (French)
* ja-som (Slovak)
* Heimen Stoffels (Dutch)
* Asbesbopispa (Italian)
* czheji (Chinese)
* kabukabu (Japanese)

## License

Apache License 2.0. See [LICENSE](LICENSE) and [NOTICE](NOTICE).

---

# SecondScreen-Next（日本語）

SecondScreen-Nextは、[farmerbb/SecondScreen](https://github.com/farmerbb/SecondScreen)（Apache License 2.0）のフォークで、TV／ミラー運用向けの機能を追加したものです。パッケージ名は `com.kabukabu.secondscreen` に変更してあるため、元のSecondScreenと共存できます。

SecondScreenは、Android端末を外部ディスプレイによく接続するパワーユーザー向けのアプリです。既存のミラーリング手段と組み合わせて使うことで、最高の体験を目指します。解像度や密度（DPI）をTVやモニターに合わせて変更したり、Chromeのデスクトップモードを常時有効にしたり、本体のバックライトを消したりできます。

* **このアプリには、root、Shizuku、またはadbシェルコマンドによる特権が必要です。root化済み端末、Shizuku、adbのいずれも無い環境では何もできません。**
* **対象はAOSP／Google系ROMの端末のみです。メーカー独自UIのROMでは正常に動作しない場合があります。**
* **このアプリ自体にミラーリング機能はありません。ミラーリングにはMHL/SlimPortアダプタや、Miracast／Chromecastなどの無線手段が必要です。**
* **解像度変更で本体側のUI要素が小さくなり押しにくくなるため、Bluetoothキーボードとマウスの併用を強く推奨します。**

## このフォークでの追加機能

* 日本語対応
* ダークテーマ（システム／ライト／ダーク、設定で切替）
* 完全自動切り替え：ディスプレイ接続で自動起動プロファイルを即適用、切断で即オフ（確認ダイアログなし）
* キーボード（IME）自動切替：接続中だけ指定のキーボードに切り替え、切断で復元（Shizuku優先、無ければroot）
* ランチャー自動切替：接続中だけ指定のランチャーに切り替え、切断で復元（Shizuku優先、無ければroot）
* 真っ黒モード：`/sys/class/backlight/*/bl_power` 経由で本体パネルを完全消灯（root必須）。ミラー出力はそのまま継続。通知アクション／クイック設定タイルから切替、接続時自動ONも可能、切断で必ず復帰
* ディスプレイごとのプロファイル割り当て、外部ディスプレイへのアプリ自動起動、真っ黒パネル時のタッチガード＋フェイルセーフタイマー、入力最適化（物理キーボード時の仮想キーボード非表示・ポインター速度）、接続中の充電上限80%（root・端末依存）

## 機能

* 解像度と密度（DPI）を簡単に変更：外部ディスプレイの解像度をフル活用。スマホでもタブレットUIを表示可能
* プロファイルベースのシンプルなUI：ディスプレイごとにプロファイルを切り替え
* 豊富なオプション：
    * BluetoothとWi-Fiを自動で有効化：キーボード、マウス、ゲームコントローラーをすぐ接続
    * Daydream（スクリーンセーバー）を自動で有効化
    * 画面の向きを横向きに固定
    * Chromeでデスクトップ版サイトをデフォルト表示：TVで本物のWebを
    * 古いTV向けのオーバースキャン対応（Android 4.3+）
    * システム全体の没入モード（Android 5.0+）
    * 本体のバックライトとバイブレーションを無効化：接続中のバッテリー節約（全端末対応ではありません）
* Taskerとの完全連携
* ディスプレイ接続時にプロファイルを自動で読み込み
* クイックアクション：プロファイルを作らなくても機能をすぐ実行
* ホーム画面ショートカット：ワンタップでプロファイルを起動

## ダウンロード

APKは[Releases](https://github.com/kabukabu-a11y/SecondScreen/releases)から入手できます。

## 権限の説明

* root、Shizuku、またはadbシェルコマンド：解像度／DPI変更、バックライト／バイブレーション無効化、Chromeのデスクトップモード、デフォルトキーボード／ランチャー切替、真っ黒モードでのパネル消灯に必要
* 「Wi-Fiへの接続と切断」「Wi-Fi接続の表示」：プロファイルでWi-Fiを有効化するために必要
* 「Bluetooth設定へのアクセス」「Bluetoothデバイスとのペアリング」：プロファイルでBluetoothを有効化するために必要
* 「他のアプリを閉じる」：解像度／DPI変更後にUIを更新するために必要。プロファイル起動前にデータ保存を済ませてください
* 「起動時に実行」：再起動後にプロファイル通知を表示するために必要
* 「システム設定の変更」：プロファイルで回転ロックと輝度設定を行うために必要

## 翻訳クレジット

* Braden Farmer（英語）
* César Parga、Adrian Brown（スペイン語）
* Christophe Romana（フランス語）
* ja-som（スロバキア語）
* Heimen Stoffels（オランダ語）
* Asbesbopispa（イタリア語）
* czheji（中国語）
* kabukabu（日本語）

## ライセンス

Apache License 2.0。[LICENSE](LICENSE) と [NOTICE](NOTICE) を参照してください。
