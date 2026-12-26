<div align="center">

<img src="../../assets/app-icon.svg" width="120" height="120" alt="Aperire アイコン" />

# Aperire

**Jetpack Compose、Navigation 3、Material 3 Expressive で構築された、ローカルファーストかつ拡張可能な Android 向け EPUB・MOBI・AZW3・AZW・FB2・TXT リーダー。統一 TypeScript リーディングステージとサンドボックス化 QuickJS ソース拡張機能を搭載。**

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

**Aperire** は、美しい組版、心地よい手触りのモーション、そして決定論的なレンダリングを追求したローカルファースト・拡張可能な Android 電子書籍リーダーです。ローカルの `EPUB`・`MOBI`・`AZW3`・`AZW`・`FB2`・`TXT` 書籍は、フォルダスキャン、クラウドストレージ、または Android の **アプリで開く** / **共有** シートから直接インポートできます。Aperire にはオンラインストアやコンテンツソースが一切内蔵されていませんが、必要に応じて外部のサードパーティ拡張機能リポジトリを追加し、サンドボックス化された **探す** エンジン（ストリーミング閲覧および EPUB3 オフラインキャッシュ）を利用できます。ローカル・リモートいずれの章も、事前構造化された HTML パイプラインを経て仮想ドメイン上の常駐 WebView（TypeScript リーディングステージ）へ流し込まれ、UI クローム、表紙トランジション、本棚管理、音声読み上げ（TTS）、データ永続化はネイティブの Jetpack Compose が統合的に制御します。

## スクリーンショット

<table>
  <tr>
    <td align="center" width="25%">
      <img src="../../assets/screenshots/phone-shelf.webp" width="100%" alt="本棚とフローティングナビゲーションドック" />
      <br />
      <sub><b>本棚</b> · フローティングドック</sub>
    </td>
    <td align="center" width="25%">
      <img src="../../assets/screenshots/phone-reader-controls.webp" width="100%" alt="ページ送りリーダーとフローティングコントロール" />
      <br />
      <sub><b>リーダー</b> · ページ送り＆操作パネル</sub>
    </td>
    <td align="center" width="25%">
      <img src="../../assets/screenshots/phone-theme-panel.webp" width="100%" alt="読書テーマと WCAG コントラストチェッカー" />
      <br />
      <sub><b>テーマ</b> · コントラスト＆パレット</sub>
    </td>
    <td align="center" width="25%">
      <img src="../../assets/screenshots/phone-theme-oled.webp" width="100%" alt="ピュア OLED ダークモードでのルビ付き縦書き組版" />
      <br />
      <sub><b>縦書き（右から左）</b> · ピュア OLED</sub>
    </td>
  </tr>
</table>

<table>
  <tr>
    <td align="center" width="50%">
      <img src="../../assets/screenshots/tablet-reader-spread.webp" width="100%" alt="タブレットの 2 段見開き読書レイアウト" />
      <br />
      <sub><b>タブレット</b> · 2 段見開きレイアウト</sub>
    </td>
    <td align="center" width="50%">
      <img src="../../assets/screenshots/tablet-reader-sidesheet.webp" width="100%" alt="タブレットの縦書き表示と組版サイドシート" />
      <br />
      <sub><b>タブレット</b> · 縦書き＆組版サイドシート</sub>
    </td>
  </tr>
</table>

## ダウンロード

- **安定版（Stable）**：[Aperire 公式サイト](https://aperire.dollchestra.com)（[APK 直接ダウンロード](https://dl.aperire.dollchestra.com/latest) · [SHA-256](https://dl.aperire.dollchestra.com/latest/sha256)）または [GitHub Releases](https://github.com/sayakaho/Aperire/releases/latest) から最新の署名済み APK を入手できます（`SHA256SUMS.txt` および SLSA ビルド来歴証明付き）。
- **ナイトリー（Nightly）**：`main` ブランチから自動ビルドされるローリングプレリリース版は [GitHub Nightly](https://github.com/sayakaho/Aperire/releases/tag/nightly) から入手できます（[APK 直接ダウンロード](https://github.com/sayakaho/Aperire/releases/download/nightly/Aperire-Nightly.apk)）。独立したパッケージ ID（`com.dollchestra.aperire.nightly`）を使用するため、安定版と共存インストール可能です。
- **対応環境**：Android 9（`API 28`）以降（Android System WebView 105 以上推奨）。
- **アプリ内アップデート**：**設定 → アプリについて → アップデートを確認** から最新版のチェックとインストールが可能です（**アップデートチャンネル** からリリースチャンネルを切り替えられます）。

## 主な機能

- **統一 Web リーディングステージ（`EPUB` / `MOBI` / `AZW3` / `AZW` / `FB2` / `TXT` / オンライン連載）**：専用の TypeScript エンジン（`web-reader`）により、クライアント側での DOM 再構築を排した滑らかな章レンダリングを実現。ローカルアーカイブだけでなく、控えめなプリロードを備えたオンデマンドのオンラインストリーミングにも対応します。
  - **ページ送り・縦スクロール・縦書き（Vertical-RTL）モード**：横書き多段ページ送り、連続縦スクロール、日本語などの右から左への縦書き組版を自在に切り替え可能。ダンピング付きプル操作による章切り替えと 2 層チャプターキャッシュを備えます。
  - **読書・学習ツール**：階層型目次ツリー、挿絵ギャラリー（透明・SVG 対応アダプティブ画板）、全文検索、しおり、脚注ポップオーバー、テキスト選択アクション（コピー・検索・共有・読み上げ・システムテキストアクション）、ロック画面メディア操作と退出時停止オプションに対応したシステム Text-to-Speech（TTS）読み上げ、自動ページめくり、簡体字・繁体字中国語変換に対応。
- **オプションの拡張機能エンジンと「探す」**：オンラインソースは一切内蔵していません。拡張機能をインストールするまで **探す** タブはデフォルトで非表示になります（**設定 → 書籍管理 → 「探す」タブ** で表示設定を変更可能）。
  - **サンドボックス化 QuickJS ランタイム**：外部 HTTPS 拡張機能リポジトリを追加し、必要なサードパーティ拡張機能をオンデマンドでインストール可能。明示的なドメイン権限確認、マニフェスト強制のドメインホワイトリスト、ホスト単位のレート制限、Cookie なしの公開アセット取得、Keystore 暗号化による任意の WebView ログイン Cookie 保存、および必須の SHA-256 検証を備えています。
- **Material 3 Expressive UI と柔軟なスタイル設定**：Jetpack Compose、Material 3 Expressive トークン、Jetpack Navigation 3（依存バージョンは [`gradle/libs.versions.toml`](../../gradle/libs.versions.toml) を参照）で構築され、予測型戻るジェスチャーや表紙からリーダーへのシームレスなトランジションを提供します。
  - **アダプティブなサーフェスとモーション**：Edge-to-Edge レイアウト、検索/TTS をシームレスに切り替える統一カプセル型フローティングドック、セグメント分割された設定リスト、動的カラー抽出（`material-kolor`）、トーナルパレットプレビュー、予測型戻る・触覚フィードバック切り替え、季節の祝日に合わせて自動切替するカスタムランチャーアイコン。
  - **厳選されたパレットとタイポグラフィ**：ライト／ダークペアのプリセット読書テーマ、カスタムテーマ作成、カスタムフォント読み込み（`TTF`/`OTF`）、Sora ベースのカスタム CSS エディターを統合。
- **本棚・メタデータ編集・履歴・統計**：ファイルマネージャーやメッセージアプリから直接書籍を開いたり共有したりでき（`ACTION_VIEW` / `ACTION_SEND`）、著者複数人・役割別クリエイターの構造化メタデータ編集とオンライン検索補完（NDL・Bangumi・Google Books）、EPUB/FB2 書き出し時のメタデータ・表紙埋め込みや TXT の EPUB 変換に対応。個別著者ごとのグループ化、カスタムカテゴリや自動分類ルール、スマートな TXT 文字コード判定・章分割、読書履歴タイムライン、読書統計も備えています。
- **ストレージ管理・ローカルバックアップ・クラウド同期**：書籍ごとのストレージ内訳表示、定期ローカル自動バックアップに加え、**Google Drive**、**OneDrive**、**WebDAV**（`HTTPS` およびローカルネットワーク／NAS 向け `HTTP`・ユーザー導入 CA 証明書対応）、**S3 互換ストレージ**による読書データ同期と書籍転送を選択利用できます。
- **多言語インターフェース**：英語、簡体字中国語（`zh-rCN`）、繁体字中国語（`zh-rTW`）、日本語（`ja`）に対応しています。

## 必要環境

| 依存環境 | バージョン / 要件 | 用途 |
| :--- | :--- | :--- |
| **Android 端末 / エミュレータ** | Android 9+（`minSdk 28`, `targetSdk 36`, `compileSdk 37`） | 実行環境 |
| **JDK** | JDK 21+（Gradle Daemon、`compileOptions` のターゲットは Java 17） | ビルド |
| **Android Studio** | Narwhal / Otter 以降を推奨 | IDE |
| **Bun** | `>= 1.x` | `web-reader` のバンドル（Gradle から自動実行）および `extensions/sdk` の型チェック |

## ビルドと実行

### ソースからのビルド

```bash
git clone https://github.com/sayakaho/Aperire.git
cd Aperire
```

1. `local.properties` が Android SDK（`sdk.dir=...`）を指していること、および `bun` が `PATH` に通っていることを確認します。
2. 接続中の端末またはエミュレータへ Debug APK をビルド・インストールします（Gradle ビルド時に `buildWebReader` が自動実行されます）：
   ```bash
   ./scripts/gradlew-serial.sh runDebug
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
| **全 Kotlin 単体テスト実行** | `./scripts/gradlew-serial.sh testAllUnit` |
| **特定テストの実行** | `./scripts/gradlew-serial.sh :<module>:<testTask> --tests "*<Name>*"` |
| **Debug APK のビルド** | `./scripts/gradlew-serial.sh assembleDebug` |
| **実機へのインストール＆起動** | `./scripts/gradlew-serial.sh runDebug` |

### リリースとバージョニング

リリースはセマンティックバージョニング（`vMAJOR.MINOR.PATCH`）に従い、[`.github/workflows/release.yml`](../../.github/workflows/release.yml) によって自動化されています。`app/build.gradle.kts` の `versionName` と [`CHANGELOG.md`](../../CHANGELOG.md) を更新し、`chore(release): vX.Y.Z` としてコミットして `main` にプッシュすると、main CI 成功後に Release ワークフローが Android Lint の実行、`Aperire-<version>.apk` への署名、`vX.Y.Z` タグの作成、SLSA ビルド来歴証明を含む `SHA256SUMS.txt` の生成、GitHub Releases への公開、および [`dl.aperire.dollchestra.com`](https://dl.aperire.dollchestra.com/latest) への同期を自動実行します。

ご自身の Google Cloud プロジェクトを使って Google Drive フォルダのフル閲覧（`drive.readonly`）を有効にしたい場合は、[Personal Build Guide](../personal-drive-build.md) をご覧ください（フォーク後に `release.yml` の `github.repository` 制限を調整するか、ローカルビルドを使用してください）。

## アーキテクチャ

Aperire は 5 つの Gradle モジュールで厳格な単方向境界をコンパイル時に強制し、分離された TypeScript リーディングステージを組み合わせています：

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
   ├──► TXT（TxtParser）、EPUB（EpubParser）、MOBI/AZW3/AZW（MobiParser）、FB2（Fb2Parser）パイプライン
   ├──► QuickJS 拡張ランタイム、ドメインホワイトリスト HTTP ブリッジ、暗号化 Cookie、EPUB3 ビルダー
   └──► Google Drive・OneDrive・WebDAV・S3 互換リモート同期／転送ゲートウェイ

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
│   ├── data/                       # Room KSP（schemas/）、DataStore、パーサー、QuickJS、クラウド同期、TTS、testFixtures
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
