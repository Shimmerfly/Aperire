<div align="center">

<img src="../../assets/app-icon.svg" width="120" height="120" alt="Aperire アイコン" />

# Aperire

**Jetpack Compose、Navigation 3、Material 3 Expressive で構築された、ローカルファーストかつ拡張可能な Android 向け EPUB・MOBI・AZW3・AZW・FB2・TXT リーダー。Rust ネイティブコア、統一 TypeScript リーディングステージ、サンドボックス化 QuickJS ソース拡張機能を搭載。**

[![Release](https://img.shields.io/github/v/release/sayakaho/Aperire?sort=semver&label=Release)](https://github.com/sayakaho/Aperire/releases/latest)
[![Stars](https://img.shields.io/github/stars/sayakaho/Aperire?label=Stars)](https://github.com/sayakaho/Aperire/stargazers)
[![Nightly](https://img.shields.io/badge/Nightly-Pre--release-0F766E)](https://github.com/sayakaho/Aperire/releases/tag/nightly)
[![CI](https://github.com/sayakaho/Aperire/actions/workflows/ci.yml/badge.svg)](https://github.com/sayakaho/Aperire/actions/workflows/ci.yml)
[![Telegram](https://img.shields.io/badge/Telegram-Community-26A5E4?logo=telegram&logoColor=white)](https://t.me/aperire_app)
[![Android](https://img.shields.io/badge/Android-9%2B-3DDC84.svg)](https://developer.android.com/)
[![Kotlin](https://img.shields.io/badge/Kotlin-Compose-7F52FF.svg)](https://kotlinlang.org/)
[![Material 3](https://img.shields.io/badge/Material%203-Expressive-6750A4.svg)](https://m3.material.io/)
[![License](https://img.shields.io/badge/License-GPLv3-blue.svg)](../../LICENSE)

[English](../../README.md) · [简体中文](README.zh-CN.md) · [繁體中文](README.zh-TW.md) · **日本語**

[公式サイト](https://aperire.dollchestra.com) · [概要](#概要) · [スクリーンショット](#スクリーンショット) · [ダウンロード](#ダウンロード) · [主な機能](#主な機能) · [必要環境](#必要環境) · [ビルドと実行](#ビルドと実行) · [アーキテクチャ](#アーキテクチャ) · [プライバシー](#プライバシー) · [ライセンス](#ライセンス)

<br />

<img src="../../assets/screenshots/cover.jpg" width="840" alt="Aperire — 頁をひらく、花がほころぶように。" />

</div>

## 概要

**Aperire** は、美しい組版、心地よい手触りのモーション、そして決定論的なレンダリングを追求したローカルファースト・拡張可能な Android 電子書籍リーダーです。ローカルの `EPUB`・`MOBI`・`AZW3`・`AZW`・`FB2`・`TXT` 書籍は、フォルダスキャン、クラウドストレージ、または Android の **アプリで開く** / **共有** シートから直接インポートできます。Aperire にはオンラインストアやコンテンツソースが一切内蔵されていませんが、必要に応じて外部のサードパーティ拡張機能リポジトリを追加し、サンドボックス化された **探す** エンジン（ストリーミング閲覧および EPUB3 オフラインキャッシュ）を利用できます。ローカル・リモートいずれの章も、Rust ネイティブの解析・HTML パイプライン（`:core:native` / UniFFI）を経て仮想ドメイン上の常駐 WebView（TypeScript リーディングステージ）へ流し込まれ、UI クローム、表紙トランジション、本棚管理、音声読み上げ（TTS）、データ永続化はネイティブの Jetpack Compose が統合的に制御します。

## スクリーンショット

<picture>
  <source media="(max-width: 640px) and (prefers-color-scheme: dark)" srcset="../../assets/readme/stage-mobile-dark.svg" />
  <source media="(max-width: 640px)" srcset="../../assets/readme/stage-mobile-light.svg" />
  <source media="(prefers-color-scheme: dark)" srcset="../../assets/readme/stage-desktop-dark.svg" />
  <img src="../../assets/readme/stage-desktop-light.svg" alt="Aperire 読書ステージ — タブレット見開き2段組、フローティング操作バー、純黒 OLED 縦書き" width="100%" />
</picture>

<picture>
  <source media="(max-width: 640px) and (prefers-color-scheme: dark)" srcset="../../assets/readme/studio-mobile-dark.svg" />
  <source media="(max-width: 640px)" srcset="../../assets/readme/studio-mobile-light.svg" />
  <source media="(prefers-color-scheme: dark)" srcset="../../assets/readme/studio-desktop-dark.svg" />
  <img src="../../assets/readme/studio-desktop-light.svg" alt="Aperire 外観スタジオ、カスタム CSS エディター、音声読み上げ" width="100%" />
</picture>

<picture>
  <source media="(max-width: 640px) and (prefers-color-scheme: dark)" srcset="../../assets/readme/ecosystem-mobile-dark.svg" />
  <source media="(max-width: 640px)" srcset="../../assets/readme/ecosystem-mobile-light.svg" />
  <source media="(prefers-color-scheme: dark)" srcset="../../assets/readme/ecosystem-desktop-dark.svg" />
  <img src="../../assets/readme/ecosystem-desktop-light.svg" alt="Aperire 適応本棚、読書履歴、読書統計" width="100%" />
</picture>

<details>
<summary><b>スマホ実機プレビュー一覧 — テーマ紙面・学習ツール・ジェスチャー・蔵書管理（20 枚）</b></summary>
<br />

<table>
  <tr>
    <td align="center" width="25%">
      <img src="../../assets/screenshots/phone-theme-wheat.webp" width="100%" alt="麦紙・デイタイム読書テーマ" />
      <br /><sub><b>麦紙</b> · デイテーマ</sub>
    </td>
    <td align="center" width="25%">
      <img src="../../assets/screenshots/phone-theme-grass.webp" width="100%" alt="若草・目に優しい緑紙面" />
      <br /><sub><b>若草</b> · ソフトグリーン</sub>
    </td>
    <td align="center" width="25%">
      <img src="../../assets/screenshots/phone-theme-paper.webp" width="100%" alt="白紙・高コントラスト昼間テーマ" />
      <br /><sub><b>白紙</b> · クリアホワイト</sub>
    </td>
    <td align="center" width="25%">
      <img src="../../assets/screenshots/phone-theme-deepsea.webp" width="100%" alt="深海ダーク読書テーマ" />
      <br /><sub><b>深海ダーク</b> · 夜間テーマ</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="25%">
      <img src="../../assets/screenshots/phone-reader-gallery.webp" width="100%" alt="全画面ピンチズーム挿絵ギャラリー" />
      <br /><sub><b>挿絵ギャラリー</b> · 拡大鑑賞</sub>
    </td>
    <td align="center" width="25%">
      <img src="../../assets/screenshots/phone-reader-search.webp" width="100%" alt="全章横断の全文検索" />
      <br /><sub><b>全文検索</b> · 前後文脈プレビュー</sub>
    </td>
    <td align="center" width="25%">
      <img src="../../assets/screenshots/phone-reader-jumptrail.webp" width="100%" alt="画面端のジャンプ軌跡からワンタップ復帰" />
      <br /><sub><b>ジャンプ軌跡</b> · 元の頁へ</sub>
    </td>
    <td align="center" width="25%">
      <img src="../../assets/screenshots/phone-reader-selection.webp" width="100%" alt="範囲選択ツールバーと辞書検索" />
      <br /><sub><b>範囲選択</b> · ハイライト＆検索</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="25%">
      <img src="../../assets/screenshots/phone-reader-gestures.webp" width="100%" alt="3×3 タップ領域カスタマイズ" />
      <br /><sub><b>ジェスチャー</b> · 3×3 タップ領域</sub>
    </td>
    <td align="center" width="25%">
      <img src="../../assets/screenshots/phone-reader-autoturn.webp" width="100%" alt="タイマー式自動頁送りインジケーター" />
      <br /><sub><b>自動頁送り</b> · タイマー連動</sub>
    </td>
    <td align="center" width="25%">
      <img src="../../assets/screenshots/phone-reader-tts-sheet.webp" width="100%" alt="システム TTS 読み上げ設定シート" />
      <br /><sub><b>読み上げ設定</b> · 話速＆タイマー</sub>
    </td>
    <td align="center" width="25%">
      <img src="../../assets/screenshots/phone-appearance-icons.webp" width="100%" alt="季節限定を含むカスタムアイコン選択" />
      <br /><sub><b>アイコン</b> · 四季限定切替</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="25%">
      <img src="../../assets/screenshots/phone-metadata-editor.webp" width="100%" alt="複数著者と表紙のメタデータエディター" />
      <br /><sub><b>書誌編集</b> · 表紙＆タグ</sub>
    </td>
    <td align="center" width="25%">
      <img src="../../assets/screenshots/phone-storage.webp" width="100%" alt="5 区分ストレージ内訳表示" />
      <br /><sub><b>ストレージ</b> · 透明な容量内訳</sub>
    </td>
    <td align="center" width="25%">
      <img src="../../assets/screenshots/phone-history.webp" width="100%" alt="読書履歴タイムライン" />
      <br /><sub><b>読書履歴</b> · 日々の足跡</sub>
    </td>
    <td align="center" width="25%">
      <img src="../../assets/screenshots/phone-theme-panel.webp" width="100%" alt="テーマカラーとコントラスト確認" />
      <br /><sub><b>テーマ</b> · 配色＆コントラスト</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="25%">
      <img src="../../assets/screenshots/phone-detail.webp" width="100%" alt="装丁の色が滲む書籍詳細画面" />
      <br /><sub><b>書籍詳細</b> · 表紙の余韻</sub>
    </td>
    <td align="center" width="25%">
      <img src="../../assets/screenshots/phone-appearance.webp" width="100%" alt="外観スタジオのライブステージ" />
      <br /><sub><b>外観スタジオ</b> · テーマ舞台</sub>
    </td>
    <td align="center" width="25%">
      <img src="../../assets/screenshots/phone-palette-preview.webp" width="100%" alt="Material 3 Expressive トーナルパレット確認" />
      <br /><sub><b>カラー確認</b> · トーナル配色</sub>
    </td>
    <td align="center" width="25%">
      <img src="../../assets/screenshots/phone-typography.webp" width="100%" alt="組版・余白調整シート" />
      <br /><sub><b>組版シート</b> · 書体＆行間</sub>
    </td>
  </tr>
</table>

</details>

<details>
<summary><b>タブレット横画面プレビュー一覧 — 見開き＆ 2 ペイン（1600×1000）</b></summary>
<br />

<table>
  <tr>
    <td align="center" width="33.3%">
      <img src="../../assets/screenshots/tablet-reader-sidesheet.webp" width="100%" alt="タブレット縦書き表示とサイド組版シート" />
      <br /><sub><b>縦書き</b> · サイド組版シート</sub>
    </td>
    <td align="center" width="33.3%">
      <img src="../../assets/screenshots/tablet-reader-vertical.webp" width="100%" alt="タブレット全画面の縦書き表示" />
      <br /><sub><b>縦書き</b> · フルキャンバス</sub>
    </td>
    <td align="center" width="33.3%">
      <img src="../../assets/screenshots/tablet-reader-controls.webp" width="100%" alt="タブレット統合フローティング操作バー" />
      <br /><sub><b>操作バー</b> · 統一ドック</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="33.3%">
      <img src="../../assets/screenshots/tablet-reader-gallery.webp" width="100%" alt="タブレット全画面挿絵ギャラリー" />
      <br /><sub><b>挿絵ギャラリー</b> · 大画面鑑賞</sub>
    </td>
    <td align="center" width="33.3%">
      <img src="../../assets/screenshots/tablet-reader-tts.webp" width="100%" alt="タブレット TTS 読み上げと現在文ハイライト" />
      <br /><sub><b>音声読み上げ</b> · リアルタイム強調</sub>
    </td>
    <td align="center" width="33.3%">
      <img src="../../assets/screenshots/tablet-reader-autoturn.webp" width="100%" alt="タブレット見開き 2 段の自動頁送り" />
      <br /><sub><b>自動頁送り</b> · 見開きモード</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="33.3%">
      <img src="../../assets/screenshots/tablet-detail.webp" width="100%" alt="タブレット 2 ペイン書籍詳細と階層目次" />
      <br /><sub><b>書籍詳細</b> · 2 ペイン目次</sub>
    </td>
    <td align="center" width="33.3%">
      <img src="../../assets/screenshots/tablet-stats.webp" width="100%" alt="タブレット読書統計ダッシュボード" />
      <br /><sub><b>読書統計</b> · トレンド分析</sub>
    </td>
    <td align="center" width="33.3%">
      <img src="../../assets/screenshots/tablet-cloud-sync.webp" width="100%" alt="タブレットクラウド同期設定" />
      <br /><sub><b>クラウド同期</b> · WebDAV / S3 / Drive</sub>
    </td>
  </tr>
</table>

</details>

## ダウンロード

- **安定版（Stable）**：[Aperire 公式サイト](https://aperire.dollchestra.com)（[APK 直接ダウンロード](https://dl.aperire.dollchestra.com/latest) · [SHA-256](https://dl.aperire.dollchestra.com/latest/sha256)）または [GitHub Releases](https://github.com/sayakaho/Aperire/releases/latest) から最新の署名済み APK を入手できます（`SHA256SUMS.txt` および SLSA ビルド来歴証明付き）。
- **ナイトリー（Nightly）**：`main` ブランチから自動ビルドされるローリングプレリリース版は [GitHub Nightly](https://github.com/sayakaho/Aperire/releases/tag/nightly) から入手できます（[APK 直接ダウンロード](https://github.com/sayakaho/Aperire/releases/download/nightly/Aperire-Nightly.apk)）。独立したパッケージ ID（`com.dollchestra.aperire.nightly`）を使用するため、安定版と共存インストール可能です。
- **対応環境**：Android 9（`API 28`）以降（Android System WebView 105 以上推奨）。
- **アプリ内アップデート**：**設定 → アプリについて → アップデートを確認** から最新版のチェックとインストールが可能です（**アップデートチャンネル** からリリースチャンネルを切り替えられます）。

## 主な機能

<picture>
  <source media="(max-width: 640px) and (prefers-color-scheme: dark)" srcset="../../assets/readme/features-ja-mobile-dark.svg" />
  <source media="(max-width: 640px)" srcset="../../assets/readme/features-ja-mobile-light.svg" />
  <source media="(prefers-color-scheme: dark)" srcset="../../assets/readme/features-ja-desktop-dark.svg" />
  <img src="../../assets/readme/features-ja-desktop-light.svg" alt="Aperire 主な機能一覧 — 統一リーディングステージ、学習補助、Material 3 スタジオ、蔵書管理・同期" width="100%" />
</picture>

<details>
<summary><b>操作ジェスチャー・キー割り当て・多言語対応</b></summary>
<br />

| 操作 / 設定 | 内容とカスタマイズ |
| :--- | :--- |
| **3×3 タップ領域** | 9 分割エリアごとに頁送り・操作バー表示・全文検索・しおり・読み上げを自由に割り当て（章端プル切替対応） |
| **ハードウェアキー** | <kbd>音量 +</kbd> / <kbd>音量 -</kbd> での頁送り割り当てや TTS 再生中のシームレスな音量制御連携に対応 |
| **ジャンプ軌跡** | 目次や脚注へ移動した後も、画面端の <kbd>戻る</kbd> カプセルから元の位置へ即座に帰還 |
| **UI 対応言語** | English · 简体中文 (`zh-rCN`) · 繁體中文 (`zh-rTW`) · 日本語 (`ja`) |

</details>

<details>
<summary><b>任意のサンドボックス化拡張エンジン（内蔵ソースゼロ）</b></summary>
<br />

- オンライン書店や初期ソースは一切内蔵せず、外部拡張を導入するまで **探す** タブは非表示です（**設定 → 書籍管理 → 「探す」タブ** で変更可能）。
- 外部 HTTPS リポジトリはネイティブの Rust **QuickJS**（`rquickjs`）サンドボックス上で動作し、SHA-256 整合性検証、マニフェストドメインホワイトリスト、明示的権限確認、レート制限、Keystore 暗号化 Cookie 保存を強制します。

</details>

## 必要環境

| 依存環境 | バージョン / 要件 | 用途 |
| :--- | :--- | :--- |
| **Android 端末 / エミュレータ** | Android 9+（`minSdk 28`, `targetSdk 36`、WebView 105 以上推奨） | 実行環境 |
| **JDK** | JDK 21+（Gradle Daemon、`compileOptions` のターゲットは Java 17） | ビルド |
| **Android SDK / NDK** | `compileSdk 37` + Android NDK（`local.properties` の `sdk.dir` または `ANDROID_HOME` / `ANDROID_NDK_HOME` で指定） | ビルド |
| **Bun** | `>= 1.x` | `web-reader` のバンドル（Gradle から自動実行）および `extensions/sdk` の型チェック |
| **Rust ツールチェーン** | Stable Rust（`rust-version 1.85+`、edition 2024）+ [`cargo-ndk`](https://github.com/bbqsrc/cargo-ndk) | `:core:native` 経由でのホストライブラリ・UniFFI バインディング・`libaperire_core.so` ビルド |
| **Android CLI / IDE *（任意）*** | `android` CLI（`runDebug` での差分インストール＆起動用）または任意のエディタ / Android Studio | 開発ワークフロー |

- **IDE 不要**：ビルド、インストール、テストはすべてターミナルから直接実行できます。スタンドアロンの `android` CLI を使用しない場合は、`runDebug` の代わりに `./scripts/gradlew-serial.sh installDebug`（または `./gradlew installDebug`）を使用してください。
- **Rust・NDK セットアップ**：[rustup](https://rustup.rs/) で Rust（`rustfmt`・`clippy` 含む）を導入後、`cargo install cargo-ndk` と `rustup target add aarch64-linux-android` を実行します（マルチ ABI リリースには `armv7-linux-androideabi`・`x86_64-linux-android` も追加；ローカル Debug は既定で `arm64-v8a`）。Gradle は `ANDROID_NDK_HOME` または `local.properties`（`ndk.dir` / `sdk.dir/ndk/`）から NDK と `libclang`（`rquickjs` bindgen 用）を自動検出し、`-PaperireRustAbis`・`-PaperireRustProfile` や環境変数 `APERIRE_RUST_ABIS` / `APERIRE_RUST_PROFILE` / `CARGO` での上書きに対応します。

## ビルドと実行

### ソースからのビルド

```bash
git clone https://github.com/sayakaho/Aperire.git
cd Aperire
```

1. `local.properties` が Android SDK（`sdk.dir=...`）を指しており、`bun` と `cargo`（`cargo-ndk` を含む）が `PATH` または `~/.cargo/bin` で利用できることを確認します。
2. 接続中の端末またはエミュレータへ Debug APK をビルド・インストールします（Gradle ビルド時に `:core:native` の Rust ビルドと `buildWebReader` が自動実行されます）：
   ```bash
   ./scripts/gradlew-serial.sh runDebug  # android CLI で差分インストール＆起動（未導入の場合は installDebug）
   ```
3. *（任意）* `web-reader/` や `extensions/` SDK コントラクトの TypeScript 型チェックや単体テストを実行する場合は、初回のみ開発依存関係をインストールします：
   ```bash
   bun install --cwd web-reader && bun run --cwd web-reader typecheck && bun test --cwd web-reader
   bun install --cwd extensions && bun run --cwd extensions typecheck
   ```

### 開発コマンド一覧

ローカルで Gradle タスクを実行する際は `./scripts/gradlew-serial.sh`（プロセス間ロックで Gradle Daemon を共有）を使用し、TypeScript チェックには `bun` を使用します（CI や単発実行では `./gradlew` も使用可）：

| 目的 | コマンド |
| :--- | :--- |
| **高速 Kotlin 型チェック** | `./scripts/gradlew-serial.sh compileAllDebugKotlin` |
| **Detekt + Compose ルール検証** | `./scripts/gradlew-serial.sh detekt` / `./scripts/gradlew-serial.sh detektDiff` |
| **Android Lint** | `./scripts/gradlew-serial.sh :app:lintDebug` |
| **静的診断一括実行** | `./scripts/gradlew-serial.sh :app:staticCheck --continue` |
| **Web Reader 型チェック** | `bun run --cwd web-reader typecheck` *(`./scripts/gradlew-serial.sh checkWebReader`)* |
| **Web Reader JS バンドル** | `./scripts/gradlew-serial.sh buildWebReader` |
| **Web Reader テスト実行** | `bun test --cwd web-reader` *(`./scripts/gradlew-serial.sh testWebReader`)* |
| **拡張機能 SDK 型チェック** | `bun run --cwd extensions typecheck` / `bun test --cwd extensions` |
| **Rust フォーマット＆Clippy** | `cargo fmt --manifest-path core/native/rust/Cargo.toml --all -- --check` / `cargo clippy --manifest-path core/native/rust/Cargo.toml --workspace --all-targets -- -D warnings` |
| **Rust コアテスト実行** | `cargo test --manifest-path core/native/rust/Cargo.toml --workspace` |
| **全 Kotlin 単体テスト実行** | `./scripts/gradlew-serial.sh testAllUnit` |
| **特定テストの実行** | `./scripts/gradlew-serial.sh :<module>:<testTask> --tests "*<Name>*"` |
| **Debug APK のビルド** | `./scripts/gradlew-serial.sh assembleDebug` |
| **実機へのインストール＆起動** | `./scripts/gradlew-serial.sh runDebug` |

### リリースとバージョニング

リリースはセマンティックバージョニング（`vMAJOR.MINOR.PATCH`）に従い、[`.github/workflows/release.yml`](../../.github/workflows/release.yml) によって自動化されています。`app/build.gradle.kts` の `versionName` と [`CHANGELOG.md`](../../CHANGELOG.md) を更新し、`chore(release): vX.Y.Z` としてコミットして `main` にプッシュすると、main CI 成功後に Release ワークフローが Android Lint の実行、ABI 分割済み APK（`Aperire-<version>-{arm64-v8a,armeabi-v7a,x86_64,universal}.apk`、および互換用の universal 版 `Aperire-<version>.apk`）への署名、`vX.Y.Z` タグの作成、SLSA ビルド来歴証明を含む `SHA256SUMS.txt` の生成、GitHub Releases への公開、および [`dl.aperire.dollchestra.com`](https://dl.aperire.dollchestra.com/latest) への同期を自動実行します。

ご自身の Google Cloud プロジェクトを使って Google Drive フォルダのフル閲覧（`drive.readonly`）を有効にしたい場合は、[Personal Build Guide](../personal-drive-build.md) をご覧ください（フォーク後に `release.yml` の `github.repository` 制限を調整するか、ローカルビルドを使用してください）。

## アーキテクチャ

Aperire は 6 つの Gradle モジュールで厳格な単方向境界をコンパイル時に強制し、分離された TypeScript リーディングステージと Rust ネイティブ加速コアを組み合わせています：

<picture>
  <source media="(max-width: 640px) and (prefers-color-scheme: dark)" srcset="../../assets/readme/architecture-mobile-dark.svg" />
  <source media="(max-width: 640px)" srcset="../../assets/readme/architecture-mobile-light.svg" />
  <source media="(prefers-color-scheme: dark)" srcset="../../assets/readme/architecture-desktop-dark.svg" />
  <img src="../../assets/readme/architecture-desktop-light.svg" alt="Aperire 機能・パイプライン構成図 — 取り込み、Rust HTML 解析、仮想ドメイン TypeScript ステージ、ネイティブ Room SSOT" width="100%" />
</picture>

```text
:app — アプリシェル、Compose 画面＆リーダーエンジン
   ├──► Navigation 3 ルート、予測型戻る、表紙トランジション、外部インポート
   ├──► 本棚、履歴、探すフィード、WebView サイトログイン、設定＆フォアグラウンドサービス
   └──► ReaderWebCanvas、WebEngineController、BookAssetProvider、TTS・検索 UI

:core:designsystem — Material 3 Expressive デザインシステム（Android Library）
   ├──► ダイナミックカラーエンジン、MotionTokens、セグメントリスト、フローティングドック、共通 UI 文言
   └──► Material Symbols Rounded 自動生成ベクターアイコン（AperireIcons）

:core:domain — 100% Pure JVM Kotlin ドメインコア（Android 依存ゼロ）
   ├──► Book、BookFormat、Chapter、Bookmark、ストレージ例外定義
   ├──► ReadingSettings、SeekMath、GestureMath、BridgeProtocol
   ├──► ExtensionContracts、ExtensionModels、RemoteBookBinding
   └──► 本棚カテゴリ、ReadingStatistics、CloudSync、VersionMath

:core:data — Single Source of Truth（SSOT）＆ Room KSP（Android Library）
   ├──► Room（KSP）+ DataStore Preferences + Keystore AES-GCM 暗号化
   ├──► アプリ専用サンドボックスストレージ、ローカル自動バックアップ、システム TTS
   ├──► Rust パーサーの薄い UniFFI ファサードとセッションプール（BookArchive、TxtParser、EpubChapterPipeline）
   ├──► Rust rquickjs 拡張ブリッジ、OkHttp ドメインホワイトリスト HTTP ブリッジ、暗号化 Cookie、エクスポートファサード
   └──► Google Drive・OneDrive・WebDAV・S3 同期／転送（Kotlin LWW マージと SigV4/WebDAV）と `.aperire` コーデックブリッジ

:core:native — Rust ネイティブ加速コア（core/native/rust、UniFFI + JNA）
   ├──► aperire-core：EPUB/MOBI/AZW3/FB2/TXT デコード、html5ever サニタイズと APRB バイナリパイプライン、rayon 並列検索、文字コード判定とチャプター分割
   ├──► 中国語簡繁変換、OpenType メタデータ、非破壊エクスポート／注入、`.aperire` ストリーミング ZIP コーデック
   └──► 拡張エンジン：rquickjs QuickJS サンドボックス、html5ever/scraper CSS・HTML ブリッジ、共有フェッチスレッドプール

:core:ai — 分離された神経 TTS ランタイム（`:ai` プロセス、AIDL + Sherpa-ONNX；Debug ビルドのみ）
   └──► debugImplementation のみで組み込み。Release / Nightly は no-op の AiRuntimeBridge（システム TTS）を使用

web-reader/ — TypeScript リーディングステージ（Gradle + Bun により自動バンドル）
   └──► app/build/generated/webReaderAssets/reader/reader-bridge.js
           ├── 常駐 App Shell、2 層 ChapterCache、ステージライフサイクル管理
           ├── 横書き多段ページ送り・連続縦スクロール・縦書き（Vertical-RTL）レイアウト
           └── タッチジェスチャー、ダンピングオーバースクロール、検索／TTS ハイライト、選択ブリッジ

extensions/ — 中立的な拡張機能 SDK TypeScript コントラクト（内蔵ソースなし）
   └──► sdk/src/index.ts
           └── 型付きホストブリッジ、マニフェストスキーマ、フィード／検索／詳細／章／認証インターフェース
```

<details>
<summary>リポジトリ構成</summary>

```text
Aperire/
├── .github/                        # CI／リリースワークフロー、テンプレート＆コミュニティ文書（CONTRIBUTING / SECURITY / CODE_OF_CONDUCT）
├── app/
│   ├── src/main/java/com/dollchestra/aperire/
│   │   ├── data/                   # フォアグラウンドサービス（TransferForegroundService、TtsPlaybackService）
│   │   ├── ui/                     # Compose 画面、ナビゲーション、探す、本棚、履歴、設定＆リーダー
│   │   ├── AperireApplication.kt
│   │   ├── AppWarmupCoordinator.kt
│   │   └── MainActivity.kt
│   ├── src/main/assets/reader/     # 静的 Web Reader アセット（reader-theme.css）
│   ├── src/main/res/               # アプリ多言語リソース（en / zh-rCN / zh-rTW / ja）、XML 設定、ドロワブル
│   ├── src/main/baseline-prof.txt  # ART AOT Baseline Profile ルール
│   ├── src/test/                   # アプリ層 JUnit / Robolectric 単体テスト＆ヘッドレス Compose UI テスト
│   ├── proguard-rules.pro          # R8 縮小・難読化ルール
│   └── build.gradle.kts
├── core/
│   ├── domain/                     # Pure JVM Kotlin モデル、リーダー演算・プロトコル、拡張機能コントラクト、統計
│   ├── ai/                         # 分離された神経 TTS ランタイム（`:ai` プロセス、Sherpa-ONNX）— debugImplementation のみ
│   ├── data/                       # Room KSP（schemas/）、DataStore、パーサー／QuickJS UniFFI ファサード、OkHttp 同期・HTTP ブリッジ、TTS
│   ├── native/                     # :core:native モジュールと内包 Rust workspace（rust/crates/{aperire-core,uniffi-bindgen}、UniFFI）
│   └── designsystem/               # MD3E テーマ、MotionTokens、共通 UI キット、AperireIcons、共有 UI リソース
├── assets/                         # アプリアイコン＆紹介用スクリーンショット
├── config/
│   ├── compose/                    # 共有 Compose コンパイラ安定性設定
│   └── detekt/                     # Detekt ＆ Compose 静的解析ルールとベースライン
├── docs/
│   ├── architecture/               # システム・サブシステム設計仕様書
│   ├── guides/                     # 外部拡張開発・実践ガイド
│   ├── i18n/                       # 多言語 README（簡体字中国語 / 繁体字中国語 / 日本語）
│   └── personal-drive-build.md     # 個人向け Google Drive OAuth ビルドガイド
├── extensions/
│   ├── sdk/                        # 中立拡張機能 TypeScript SDK とプロトコルコントラクト
│   └── package.json
├── fastlane/metadata/              # ストア・F-Droid 向けリリースメタデータ
├── gradle/libs.versions.toml       # 集中依存関係カタログ（Compose BOM、M3E、Nav3、Room など）
├── scripts/                        # Material Symbols アイコン生成（icons.ts）、直列 Gradle ラッパー＆CI スクリプト
├── web-reader/
│   ├── src/                        # ステージ制御、レイアウト、キャッシュ、ジェスチャー、選択、ブリッジ、テスト
│   └── package.json
├── AGENTS.md                       # AI コーディングエージェント向けアーキテクチャ規約と検証方針
├── CHANGELOG.md                    # リリース変更履歴（英語 / 簡体字中国語）
├── LICENSE                         # GNU GPL v3.0 以降
├── PRIVACY.md                      # プライバシーポリシーおよび Google API 限定使用の開示
└── THIRD_PARTY_NOTICES.md          # サードパーティ OSS ライセンス表記
```

</details>

### ドキュメント

包括的なアーキテクチャドキュメント、技術仕様、コントリビューター向けガイドは [ドキュメントポータル](../README.md) にまとめられています：

- **アーキテクチャ**：[システム概要](../architecture/overview.md) · [ディレクトリ構成](../architecture/directory-structure.md) · [フォーマット解析・取り込みパイプライン](../architecture/book-ingestion-and-parsers.md) · [TXT パイプライン](../architecture/txt-pipeline.md) · [Web リーダーエンジン](../architecture/web-reader-engine.md) · [拡張機能エンジン](../architecture/extensions.md) · [データ永続化](../architecture/data-persistence.md) · [クラウド同期](../architecture/cloud-sync.md) · [デザインシステム](../architecture/design-system.md)
- **ガイド**：[外部拡張開発ガイド](../guides/extension-development.md) · [個人向け Google Drive ビルドガイド](../personal-drive-build.md)

コントリビューションガイドラインについては [`CONTRIBUTING.md`](../../.github/CONTRIBUTING.md)、コーディングエージェント向けのルールと不変条件については [`AGENTS.md`](../../AGENTS.md) を参照してください。

## プライバシー

Aperire はローカルファーストで設計されており、オンラインソースの内蔵、開発者バックエンドサーバーの運用、アナリティクスやテレメトリの収集を一切行いません。ローカルストレージ、ユーザーが任意で導入するサードパーティ拡張機能（HTTPS リポジトリ取得、ドメインホワイトリスト制 QuickJS サンドボックス、Keystore 暗号化による任意の WebView ログイン Cookie、必須の SHA-256 検証）、任意のクラウド同期プロバイダ（Google Drive、OneDrive、WebDAV、S3 互換ストレージ）、オンライン表紙検索、およびアプリ更新チェックの詳細については [`PRIVACY.md`](../../PRIVACY.md) をご確認ください。

## ライセンス

[GNU General Public License v3.0 or later](../../LICENSE)（`GPL-3.0-or-later`）の下で公開されています。

## Star History

<div align="center">
  <a href="https://www.star-history.com/#sayakaho/Aperire&Date">
    <picture>
      <source media="(prefers-color-scheme: dark)" srcset="https://api.star-history.com/svg?repos=sayakaho/Aperire&type=Date&theme=dark" />
      <source media="(prefers-color-scheme: light)" srcset="https://api.star-history.com/svg?repos=sayakaho/Aperire&type=Date" />
      <img alt="Star History Chart" src="https://api.star-history.com/svg?repos=sayakaho/Aperire&type=Date" />
    </picture>
  </a>
</div>
