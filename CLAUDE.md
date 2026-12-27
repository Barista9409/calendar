# このリポジトリでの作業ルール

## 言語
- ユーザーへの返答は**必ず日本語**で書く。途中経過のログ・進捗の一言・ツール実行の説明も含めて、英語は使わない。
- コミットメッセージ・リリースノート・コード内コメントも日本語で書く。

## リリース前の確認（必須）
- 過去に指摘された不具合が再発しないよう、リリース前に必ず `docs/QA_CHECKLIST.md` の全項目を確認する。
- 作業環境で `./gradlew assembleDebug testDebugUnitTest` が成功してからリリースする（リリースの workflow でも単体テストとビルドが走る）。失敗したままリリースしない。
- GitHub の Android CI は push では動かさない（Actions の使用量を抑えるため。必要なときだけ手動で実行）。
- 新しく不具合を指摘されたら、直すときに再発防止のテストかチェック項目を `docs/QA_CHECKLIST.md` に追加する。
- 画面を足したり変えたりしたら、その画面を実際に描くテスト（ScreenRenderTest）と ViewModel を作るテスト（ScreenStartupTest）を足す。単体の計算だけのテストで済ませない。
- ViewModel の `init` はクラスの最後に置く（状態を宣言する前に使うと、開いた瞬間に落ちる）。

## リリース手順
- `release.yml` を workflow_dispatch（入力：version, notes）で実行する。versionCode は major*10000+minor*100+patch。
- 開発ブランチは `ccr-c97901f9-l14wzh`。

## 方針
- 特に指定がない動きは Google カレンダーに合わせる。
- ウィジェットは月（Android 標準の RemoteViews、今月から 3 か月を上下スクロール、見出しタップで今日へ）と日（Glance、予定リスト）の 2 種類。

## 個人情報（公開リポジトリ）
- このリポジトリは公開する。ユーザーのメールアドレス・名前・家族やカレンダーの名前・予定の内容・学校名・人名を、コード・テスト・画像・ドキュメント・コミットメッセージに入れない。
- テストや見本には「me@example.com」「わが家」「習い事」「会議」などのダミーを使う。スクリーンショットの内容をそのまま写さない。

## 重要データの控え
- 重要なデータ（署名鍵の情報、Secrets の名前、パッケージ名、リリース手順、外部データとライセンス、大事な決めごと）が変わったら、Barista9409/Keywords の apps/calendar/README.md（Secrets の値は SECRETS.md）も更新する

## 共通の知識（knowledge）
- 作業を始めるとき、非公開の Barista9409/knowledge を用意して（なければ `add_repo` で push できる形で追加し、clone。あれば `git pull`）、`README.md` と `rules.md` を読む。`topics/` は関係するものだけ読む
- ほかのアプリでも役に立つことが分かったら、knowledge の README の書き方に従って書き、push する（許可は取らなくてよい）
- knowledge が使えないときは、そのことを一言伝えて作業を続ける。公開リポジトリに knowledge の中身を写さない
