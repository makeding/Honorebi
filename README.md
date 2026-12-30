<p align="center">
  <img src="app/src/main/res/drawable/tv_banner.png" alt="Honorebi logo" width="640" />
</p>

# Honorebi

**Honorebi** （Komorebi fork）は、KonomiTV、EDCB、EPGStation、Mirakurun、Jellyfin、TV Input Framework に対応した、Android TV 向け視聴クライアントアプリです。
モダンな UI と直感的なリモコン操作、安定したストリーミング制御を組み合わせ、快適なテレビ視聴体験を提供します。

---

## このフォークについて
このリポジトリは、Komorebi を Android TV / Fire TV で毎日使うために調整した fork です。  

KonomiTV 系バックエンドとの相性、録画・追いかけ再生、字幕、Jellyfin、SMB、TIF、リモコン操作、起動時の扱いやすさを重点的に強化しています。

この fork は、通常の KonomiTV ではなく、[makeding/HonomiTV](https://github.com/makeding/HonomiTV) に合わせて組み合わせて利用することを前提にしています。

### 🏠 ホーム・UI・操作性
* **Honorebi として共存可能**: アプリ名と `applicationId` を分離し、元の Komorebi と同じ端末に入れて比較・移行できます。
* **起動・画面遷移の高速化とオフライン起動**: `AppContentStore` 共有キャッシュとホーム同期の並列化で待ち時間を減らし、サーバー未接続時でもローカルキャッシュから継続できます。
* **ホームの利便性向上**: タイル編集からのチャンネルショートカット配置、左ナビゲーションバー (`LauncherNavRail`) の手動折りたたみ、番組カード／履歴カードの長押し操作に対応しています。

* **「続きから見る」と視聴履歴の改善**: 視聴完了済み（95% 以上／残り 2 分以下）や 5 秒以下の項目を除外し、カード長押し／MENU キーから履歴の個別削除（HonomiTV アカウント双方向同期）ができます。
* **ライブ視聴の軽快化と導線整理**: 上キーから開けるクイックチャンネル切替（GR / 放送中アニメ分離）、サブメニュー・ロゴ読み込み・背景同期の軽量化、ライブ画面からの追いかけ再生導線、フォーカス／戻る操作の安定化を行いました。

### 🎬 プレイヤー・字幕・コメント
* **共通プレイヤーシェルと統一字幕レイヤー**: ライブ／録画／SMB／Jellyfin で `PlayerShell` と統一字幕レイヤー（ARIB / Media3 `SubtitleView`、PGS などの画像字幕）を共有し、音声・字幕・再生速度・キャプチャのサブメニューと操作感を揃えています。L 字拡大時も字幕が一緒に拡大されないよう分離しています。
* **録画・追いかけ再生の強化**: HLS playlist 更新、keep-alive、再準備時の字幕リプレイ抑制、HonomiTV の `seek-position` API による高速シーク再開、4x4 キーフレームグリッド、シーン検索タイル表示、再生終了時メニューと次エピソードのカウントダウン再生、CM スキップモード（オフ／手動／自動）を追加しています。
* **ARIB 字幕 (b62) の拡張と安定化**: `libaribcaption` (`makeding/libaribcaption`, `b62`) ベースの native デコードとオーバーレイ表示に寄せ、b62 字幕対応を拡張しています。自動消去・無期限字幕やホットパスの変換削減も調整しています。
* **流れるコメントの改善**: `DanmakuView` → `DanmakuSurfaceView` 化で一瞬停止を改善し、SurfaceView の hole punch 対策で描画順を固定しています。OpenGL ES 3.0 描画（Beta）も選択できます。
* **L 字クロップ・画面オフ・時計**: `PlayerCropOverlay` の直接調整モードとキー操作ヒント、画面オフ再生（Xiaomi / MediaTek RenderService ではパネル消灯、その他端末は黒画面）、プレイヤー時計表示（常に表示／ニュースを除く／表示しない）を備えています。

### 🎧 Jellyfin 統合（VOD・音楽・カラオケ）
* **独立した Jellyfin タブ**: 動画 (VOD) と音楽ライブラリを専用タブから閲覧でき、サーバー／ユーザー／ライブラリ単位のソート記憶・ランダム順、`HomeSnapshotCache` による高速表示、内蔵／外部字幕に対応しています。
* **音楽プレイヤー & カラオケモード**: 同期／非同期歌詞（ルビ・オフセット調整・間奏表示）、カラオケステージ、再生キューの保存・シャッフル・クラウドレジューム、音源バリエーション切替、アーティストロゴ表示、お気に入り、バックグラウンド再生・メディアコントロールに対応しています。
  * **※ カラオケ機能向け Jellyfin プラグイン**: 歌詞のルビ（フリガナ）表示、音源バリエーション（インスト等）切替、再生キューのクラウドレジューム、歌詞付き曲一覧などの一部機能は Jellyfin サーバー側プラグイン [makeding/jellyfin-plugin-lrclib](https://github.com/makeding/jellyfin-plugin-lrclib) に依存します。Jellyfin 管理画面の「プラグイン → リポジトリ」に `https://lrclib.pages.dev/repo.json` を追加して導入してください。
* **リモート再生制御**: 別の Jellyfin クライアントから再生・停止・シーク・キュー操作・音量調整ができ、プレイリストの展開や既存プレイヤー／カラオケ画面の維持に対応しています。

### 📁 SMB ファイルライブラリ
* **ExoPlayer 統合と外部チャプター**: libVLC 依存を外して録画プレイヤーと同じ操作体系へ統合し、`.chapter` / `.chapter.txt` 外部チャプターの自動読み込み・競合解決・ピン留めに対応しています。
* **字幕機能の強化**: 内蔵字幕および `.ass` / `.ssa` / `.srt` 外部字幕の自動マッチング・手動選択、タイミング調整 HUD、スタイル・文字サイズ設定、OSD 回避アニメーションに対応しています。SMB と Jellyfin の ASS / SSA は libass で描画し、字幕領域ごとに共通の OSD 回避処理を適用します。
* **視聴履歴・プライバシー・接続**: SMB 視聴履歴と自動サムネイル取得、フォルダ単位の「視聴履歴を記録しない」設定（サブフォルダ継承）、タイトル表示モード切替（フレンドリー／ファイル名そのまま）、`setup-web`／アプリからの接続テストに対応しています。

### 📺 TV Input Framework (TIF)・HDMI・無信号画面
* **TIF チューナーの実況コメントと共通 OSD**: ONID / SID を照合して NX-Jikkyo に直接接続でき、ISDB チャンネルでは通常ライブ視聴と共通の OSD・字幕・コメント・音声切替を利用できます。
* **HDMI-CEC キー転送**: MediaTek (`com.mediatek.tis`) の CEC 子入力では十字キー・決定・短押し Back・Home キーを入力機器へ転送し、Back 長押し／Menu でローカル操作画面を開きます。
* **無信号画面のカスタマイズ**: 15 種類のビジュアルスタイル、全画面リアルタイムプレビュー、アクセントカラー切替に対応しています。

### 🔗 接続・リモート操作・アカウント・設定
* **サーバー自動検出 & Quick Connect**: TV／スマホの設定画面から Jellyfin / HonomiTV を UDP 自動検出し、選択するだけで接続先を入力できます。Jellyfin のログインは Quick Connect とパスワード認証の両方に対応しています。
* **ヘッダープロファイル & システムアカウント復元**: 任意の HTTP ヘッダーや Cloudflare Access Service Token をプロファイルとして複数バックエンドで共有でき、Android TV のシステムアカウントに接続設定・認証情報を保存してアプリデータ消去後の自動復元に対応しています。
* **HonomiTV Web UI リモート操作 & Cast 制御**: ペアリングした Web UI からライブ／録画の起動、再生・一時停止・停止・音量・任意位置シーク、チャプター送り／戻し、CM 区間復帰、CM スキップ設定の切替ができます。Cast パネルからの入力切替と端末ごとのアクセス制御 (`ACCOUNT` / `LAN` / `OFF`) にも対応しています。
* **カスタムスクリーンセーバーと H Guide**: `setup-web`（スマホ）からの画像アップロード・管理、テレビ側のアルバム／ストレージ別サムネイル選択画面、HonomiTV の H Guide 連携（番組表・予約での関連画像表示）を備えています。

### 🔧 アップデート・保守・ビルド
* **アップデート確認**: 初回対話時・スリープ復帰時の自動チェックと、「設定」→「アプリ情報」からの手動チェック・ベータ版受信設定に対応しています（ダウンロード・適用は確認ダイアログ経由）。
* **依存・ビルド整備**: パッチ済み Media3 (`1.11.1-komorebi7`) と `scripts/build-media3-local.sh`（作業ディレクトリ上限 4GiB）、自前フォークの `libaribcaption` サブモジュール、上流 EDCB 修正の cherry-pick（本 fork では追加検証なし）を取り込んでいます。

## ⚠️ 初回セットアップとバックエンド環境について
* **EPGStation v2 単独での利用**: 「接続」→「EPGStation」でサーバーのアドレスとポート（標準は 8888）を設定します。複数の接続先がある場合は「メインシステム」で EPGStation を選びます。ライブ視聴には EPGStation 側で TS の m2ts 配信設定が必要です。
* **初回セットアップ**: 初回起動時に、画面の案内に従って接続先（HonomiTV / KonomiTV、EDCB、EPGStation、Jellyfin、および必要に応じた Mirakurun）を設定します。
* **KonomiTV を利用する場合**: この fork は [makeding/HonomiTV](https://github.com/makeding/HonomiTV) fork との併用を前提にしています。録画再生や追いかけ再生など、一部の挙動はこの HonomiTV fork 側の API / ストリーミング実装に合わせています。
* **EDCB を利用する場合**: 録画番組への「直接アクセス」や「トランスコード視聴」を利用するためには、連携スクリプトの配置が必要です。各リリースに添付されている `Komorebi Configurator`（Windows用）または `setup.sh`（Linux用）を実行し、最新の `resolver.lua` を設定してください。
* **Jellyfin のカラオケ機能を利用する場合**: 歌詞のルビ表示、音源バリエーション切替、再生キューのクラウドレジューム、歌詞付き曲一覧など一部のカラオケ機能を利用するには、Jellyfin のプラグインリポジトリに `https://lrclib.pages.dev/repo.json` を登録し、[makeding/jellyfin-plugin-lrclib](https://github.com/makeding/jellyfin-plugin-lrclib) をインストールしてください。

### ヘッダープロファイル / Cloudflare Access

「接続」→「ヘッダープロファイル」からスマホの設定画面を開き、名前付きプロファイルに任意の HTTP ヘッダーを追加し、KonomiTV / Mirakurun / EDCB / EPGStation / Jellyfin ごとに適用できます。同じプロファイルは複数の接続先で共有できます。

Cloudflare Access では、プロファイル内の「Cloudflare Access を追加」から Service Token の Client ID と Client Secret を入力し、対象バックエンドに割り当てます。Access 側でもその Service Token を許可してください。従来の Cloudflare Access 設定は既存の接続対象を維持してプロファイルに移行します。

### リモート再生・操作（HonomiTV / Jellyfin）

* **HonomiTV Web UI / Cast パネル**: ペアリングした HonomiTV の Web UI から、ライブ・録画の起動に加えて、再生・一時停止・停止・音量・任意位置シーク、チャプター送り／戻し、CM 区間復帰、CM スキップ設定の切替ができます。Cast パネルからの入力切替と端末ごとのアクセス制御 (`ACCOUNT` / `LAN` / `OFF`) にも対応しています。
* **Jellyfin リモート再生**: Jellyfin にログインすると、Honorebi が Jellyfin のリモート再生先として表示されます。別の Jellyfin クライアントから動画や音楽を指定し、再生・一時停止・シーク・前後の項目への移動・音量を操作でき、指定した開始位置とキューを既存の Jellyfin プレイヤーに引き渡します。

---

### 本体のテレビ入力を使う

* **クイック切替**: ホーム右上の「TV入力」から HDMI やチューナーを開けます。
* **メインシステムとして使用**: 接続設定で「TV Input Framework」を選ぶと、Android TV 登録済みのチューナー・HDMI をライブ画面から選局できます（録画・予約は対象外。チューナーの番組表には TV 番組一覧へのアクセス許可が必要）。
* **ISDB チューナー連携**: ONID / SID を照合して NX-Jikkyo に直接接続でき、通常ライブ視聴と共通の OSD・字幕・コメント・音声切替に対応しています。
* **HDMI-CEC / Cast**: MediaTek (`com.mediatek.tis`) の CEC 子入力では十字キー・決定・短押し Back・Home を入力機器へ転送します（Back 長押し / Menu でローカル操作）。Cast パネルからの入力切替にも対応しています。
* **端末別の注意点**: Sony BRAVIA では字幕以外の視聴に対応。TCL 製テレビではチャンネルロゴが表示されない場合があります。

## 💻 動作環境

以下の環境で動作確認しております。Android 7.1.2、Fire OS 6以上のOSが必要です。（おおよそ2021年以降の機種であれば利用できると思います）
機種ごとの確認報告などは作者X([@wosign](https://x.com/wosign))へご連絡いただければ、とても嬉しいです。

* REGZA 55X8900K (Android TV 10)
* Fire TV Stick 4K Max 第一世代 (Fire OS 7 Android 9ベース)
* Fire TV Stick 4K Max 第二世代 (Fire OS 8 Android 11ベース)
* Mirakurun（4.0.0-beta.16）＋KonomiTV v0.13.0 beta
* EDCB-Wine（xtne6f版EDCB＋EMWUI）等の Linux/Windows EDCB 環境
* LinuxネイティブEDCB（xtne6f版EDCB 260331リリース＋EMWUI）環境

---

## 📱 実装済み機能

### 🏠 ホームタブ
アプリ起動時に最初に表示される、Komorebiのポータル画面です。テレビの大画面に最適化されたリッチなUIで、今すぐ見たいコンテンツへ直感的にアクセスできます。

<img width="960" height="540" alt="ホームタブ" src="assets/screenshots/01_home.png" />

* **ダイナミック・ヒーローダッシュボード**: リモコンのフォーカス移動に合わせて、バックグラウンドで高速にAPIと通信し、高画質な背景画像や番組のあらすじ、視聴プログレスバーがシームレスなアニメーションとともに切り替わります。
* **時間連動テーマ**: 朝・昼・夕方・夜の時間帯に合わせて、自動的にUIのカラーパレットや背景のグラデーションが美しく変化する「木漏れ日」「カイル」テーマを搭載。時間帯ごとのエモーショナルな配色で視聴体験を彩ります。

  ※ 設定画面→ホーム画面設定からライトテーマ、ダークテーマ、時間連動テーマの切り替えが可能です

### 🎧 Jellyfin タブ（動画・音楽・カラオケ）
Jellyfin の動画 (VOD) と音楽ライブラリを独立したタブから利用できます。

* **動画・音楽ライブラリ**: サーバー・ユーザー・ライブラリごとのソート設定とランダム順の保持、`HomeSnapshotCache` によるホーム画面の高速表示、内蔵／外部字幕の切り替えに対応しています。
* **音楽プレイヤー & カラオケモード**: 同期／非同期歌詞（ルビ対応・オフセット調整）、カラオケステージ、再生キューの保存・シャッフル・レジューム、音源バリエーション切替、アーティストロゴ表示、お気に入り、バックグラウンド再生・メディアコントロールを備えています。
  * ルビ表示・音源バリエーション切替・クラウドレジューム・歌詞付き曲一覧などの一部機能には、Jellyfin プラグイン [makeding/jellyfin-plugin-lrclib](https://github.com/makeding/jellyfin-plugin-lrclib)（リポジトリ: `https://lrclib.pages.dev/repo.json`）が必要です。

### 📡 ライブタブ & ライブ視聴画面 (Live Player)
現在放送中のテレビ番組を、直感的な操作で快適に探して視聴するための機能群です。

<img width="960" height="540" alt="ライブタブ" src="assets/screenshots/02_live.png" />

* **アプリ内PiP（ピクチャー・イン・ピクチャー）**: ライブ視聴中や録画再生中にリモコンの「戻るキー」を長押しすると小窓表示になり、番組を見ながら録画の検索や番組表の確認などのマルチタスクが可能です。
* **L字クロップ機能**: ニュース番組等のL字画面（情報テロップ）に合わせて、映像だけをクロップして画面いっぱいに拡大表示できます。
* **多様なバックエンド対応**: KonomiTV、Mirakurunに加え、EDCB（EMWUI経由のトランスコード再生・二画面同時視聴）にも完全対応しています。
* **サブチャンネル表示切替**: 設定からサブチャンネルの表示・非表示を簡単に切り替え可能です。


* **直感的なザッピングUI**: 視聴を止めずに「下キー」でチャンネルのミニリストを展開し、「左右キー」でシームレスにチャンネル切り替えが可能です。「上キー」からは主/副音声、字幕、ストリーミング画質の変更が行えるサブメニューへアクセスできます。
* **実況コメントのリアルタイム同期**: KonomiTV等のAPIと連携し、専用エンジンでテレビ画面上にコメントを滑らかに描画します。
* **マニアックな信号情報表示**: 特定のキー操作で、現在の映像解像度、フレームレート、音声フォーマット等を画面左上に表示する「REGZA風オーバーレイ」を搭載しています。

### 🎬 ビデオタブ & 録画視聴画面 (Video Player)
録画した膨大な番組ライブラリから見たい番組を素早く見つけて再生するためのポータル画面です。

<img width="960" height="540" alt="ビデオタブ" src="assets/screenshots/04_video.png" />

* **自動CMチャプタースキップ**: TvtPlayのチャプターファイルやKonomiTVのメタデータに含まれる「CM区間」を自動判定し、本編のみを連続再生します。
* **EDCB 直接アクセス & トランスコード視聴**: EDCB環境において、`api/xcode` を利用した柔軟な画質でのトランスコード再生や、シークが高速になる公開フォルダへの「直接アクセス」をサポートします。

<img width="960" height="540" alt="Image" src="https://github.com/user-attachments/assets/66341a78-96a4-49bd-9977-9d59853920fd" />
<img width="960" height="540" alt="Image" src="https://github.com/user-attachments/assets/af6bbb3e-e210-49e7-9f6f-556e4e6d50c1" />

* **スマートスキップ機能**: 番組にチャプター情報が含まれているかどうかで、リモコン操作が自動的に最適化されます。
  * 短押し: 30秒スキップ / 10秒戻し
  * 長押し（チャプターあり）: 次/前のチャプターへ瞬時にジャンプ
  * 長押し（チャプターなし）: 3分スキップ / 1分戻し（CM飛ばしに最適）
* **シーンサーチ（チャプター一覧）**: 下キー長押しで画面下部にチャプターのサムネイル画像とタイムラインを一覧表示し、見たいシーンへ一気にジャンプ可能です。

### 🗂️ 録画リスト画面
数千〜数万件に及ぶ録画ライブラリを管理・検索する総合画面です。

<img width="960" height="540" alt="録画リスト画面" src="assets/screenshots/10_record_list.png" />


* **多角的なカテゴリ・フィルター**: 「未視聴」「シリーズ別」「ジャンル別」「曜日別」など、多様な切り口で瞬時に絞り込みが可能。
* **スマートキーワード自動予約**: 録画リストの単発番組のサブメニューから、直接「キーワード自動予約」の条件を手軽に作成できるようになりました。
* **フォーカス迷子の徹底排除**: 独自の `FocusTicketManager` と半透明オーバーレイ機構により、TV特有の「非同期描画と十字キー操作のズレ」を解決し、確実に元の位置へフォーカスが復帰します。

### 📺 放送中（On Air）
現在放送中のクール別番組（アニメ・ドラマなど）を曜日ごとのカレンダー形式で一覧表示し、未録画話数や放送局・放送時刻をひと目で把握できる Honorebi 独自機能です。

<img width="960" height="540" alt="放送中（On Air）" src="assets/screenshots/08_onair.png" />

### 📁 ファイルライブラリ (SMB)
NASや共有フォルダ上のメディアファイルを直接再生できる新機能です。

* **SMBダイレクト再生**: SMB 上の動画ファイルを既存の ExoPlayer ベースの再生画面で扱えるようにし、録画再生と同じ操作体系でネットワーク越しのファイルを再生できます。
* **ハイブリッド・チャプター解析**: 動画と同じ階層にある `.chapter` (TvtPlay形式) や `.chapter.txt` (Amatsukaze形式) の外部チャプターを自動で読み込みます。MP4内部のチャプターとも自動で競合を解決し、シークバーに「CMスキップ帯」と「マーカー」を統合して表示します。
* **ピン留め機能**: よくアクセスするフォルダやファイルを「決定ボタン右メニュー」からピン留めし、一発で開けるショートカット機能を提供します。

### 📅 番組表タブ
テレビの大画面で一覧性が高く、サクサク動作する電子番組表（EPG）です。

<img width="960" height="540" alt="番組表タブ" src="assets/screenshots/05_epg.png" />

* **高速・なめらかな描画エンジン**: Canvasを用いた独自の描画エンジンを採用し、数日分・数十チャンネルの巨大なグリッドでもカクつくことなくシームレスにスクロール可能です。
* **UIブラッシュアップ**: 左側の時間軸（時間バー）の背景色がテーマのベースカラーに馴染む合成色で描画され、ライトモードや時間連動テーマ適用時でもUIが美しく調和します。



### ⏰ 録画予約タブ
市販のハイエンドレコーダーを凌駕する高度な予約管理システムです。

* EPGからのワンボタン予約に加え、除外キーワード、あいまい検索、重複回避（しない/同一/全チャンネル）、優先度設定、イベントリレー追従、録画後実行バッチの指定など、マニアックな条件をテレビ画面から直接設定できます。


---

## 🛠 付属ツール
Komorebiの視聴体験を最大化するため、以下のツールを同梱しています。

* **Komorebi Configurator (`setup.sh` / Windows版ツール)**: EDCBでの「直接アクセス」に必要なシンボリックリンクやパス変換スクリプト(`resolver.lua`)を自動設定・更新します。
* **Komorebi Thumbnailer**: 録画ファイルからシークバー用のサムネイル画像（`.tile.webp`）を自動生成するツールです。

---

## ⚙️ 技術構成
最新のAndroid開発標準技術（Modern Android Development）を採用し、オールKotlin・Jetpack Composeで構築されています。

* **UI**: Compose for TV (TV Material3)
* **アーキテクチャ**: MVVM + Clean Architecture
* **DI**: Dagger Hilt
* **メディア再生**: Media3 (ExoPlayer、ローカルパッチ版 `1.11.1-komorebi7`) + `org.jellyfin.media3:media3-ffmpeg-decoder`
* **コメント描画**: DanmakuFlameMaster のハードウェア描画（標準）、Honorebi の OpenGL ES 3.0 描画（Beta）、DanmakuFlameMaster の従来描画を設定で選択できます。OpenGL 版の配置処理は [xqq/libwtfdanmaku（405952d）](https://github.com/xqq/libwtfdanmaku/tree/405952d90f6247375f053813dea2d5a61447536a/src) の Kotlin 移植です。スクロール・上固定・下固定を別々に配置し、実況・録画の色、サイズ、改行を反映します。描画が遅れたフレームでは経過時間に応じた位置から表示し、一時停止中はコメントも停止します。
* **バックグラウンド処理**: WorkManager

---

## ビルド方法

UI は Android のシステムフォントを使用します。字幕用のフォント (`kosugi_maru_regular.ttf` / `rounded-mplus-1m-arib.ttf`) は `app/src/main/assets/fonts/` に同梱されているため、別途追加する必要はありません。

### 必要な環境

* JDK 21 / Android SDK (`compileSdk = 37`, `minSdk = 24`, `targetSdk = 34`, NDK `28.2.13676358`, CMake `3.31.6`)
* Node.js / `pnpm`（`preBuild` で `setup-web` と隣接リポジトリ `../aribdatabroadcast` をビルドします）
* Nix を使う場合はリポジトリ直下の `flake.nix`（`nix develop`）で必要なツール一式を用意できます。

### サブモジュールと依存関係

* Git サブモジュール（`libaribcaption` / `libaribtlv` / `tlvdemux`）を取得してください。
* パッチ済み Media3 アーティファクト（`1.11.1-komorebi7`）は `local_repo/` に含まれており、音声用の FFmpeg デコーダーは `org.jellyfin.media3:media3-ffmpeg-decoder` を利用するため、`media/` のクローンや手動の FFmpeg クロスコンパイルは不要です。
* `third_party/media3/` のパッチを更新して `local_repo/` を再生成する場合のみ、`scripts/build-media3-local.sh` を使用します。
* 関連バックエンド／プラグイン: [makeding/HonomiTV](https://github.com/makeding/HonomiTV)（推奨テレビバックエンド）、[makeding/jellyfin-plugin-lrclib](https://github.com/makeding/jellyfin-plugin-lrclib)（Jellyfin カラオケ向けプラグイン、リポジトリ URL: `https://lrclib.pages.dev/repo.json`）

```sh
git submodule update --init --recursive
./gradlew assembleDebug
```

---

## 🤝 SpecialThanks!
本アプリの開発にあたり、以下の素晴らしいプロジェクトと成果物を活用させていただいております。

* **[tsreadex](https://github.com/xtne6f/tsreadex)**: TS ストリーム解析および読み込み処理の基盤。
* **[libaribcaption](https://github.com/xqq/libaribcaption)**: ARIB STD-B24 字幕デコード処理の提供。
* **[libass](https://github.com/libass/libass)**: ASS / SSA 字幕の描画。
* **[KonomiTV](https://github.com/tsukumijima/KonomiTV)**: 強力な API バックエンドおよび配信プラットフォーム。
* **[Mirakurun](https://github.com/Chinachu/Mirakurun)**: チューナー管理および配信 API。
* **[DanmakuFlameMaster](https://github.com/bilibili/DanmakuFlameMaster)**: ニコニコ実況およびNX-Jikkyoのコメント表示。|-> 作者の方は逝去されています。長年の貢献に感謝し、心よりご冥福をお祈りいたします。R.I.P.
* **[Kosugi Maru](https://github.com/googlefonts/kosugi-maru)**: ARIB 字幕表示用の丸ゴシック体。


---
**Honorebi** の最新の進化をぜひお楽しみください！
さらなる改善案やバグ報告、特定のデバイスでの動作報告も、GitHub Issue や X にてお待ちしております。
