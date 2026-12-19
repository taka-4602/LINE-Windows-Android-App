# [前回](https://github.com/taka-4602/LINE-Chrome-Android-App) の続きです！  
作った経緯も設計思想も、前回と同じ自己中クライアントです
# LINE-Windows-Android-App <img src="https://github.com/taka-4602/LINE-Windows-Android-App/blob/main/img/icon.png?raw=true" width="8%">
Windows版LINEのAndroidアプリケーション  
[taka-4602/LINE-Chrome-Android-App](https://github.com/taka-4602/LINE-Chrome-Android-App) を元ネタに、プロトコル調査（`recon/` の Python）→ Kotlin 実装の流れで作った  
Chrome Extension 版と違ってPC 版としてログインする  
すでにビルド済みのアプリは [ここ](https://github.com/taka-4602/LINE-Windows-Android-App/releases/tag/apk) からどうぞ

## アプリの説明とデモ
LINE非公式クライアントのAndroidアプリ  
そこそこ昔にサブ端末機能が追加されたので「でもけっきょく2台までしかログイン出来ないのかよ、足りるわけないだろ😡」って人向けになりそう、それか物好き  

### メッセージング
- QR ログイン（PIN 確認あり、2回目以降は証明書で PIN レス）
- E2EE テキスト送受信（レターシール v2 = AES-256-GCM、v1 = AES-CBC）
- グループ E2EE（E2EEGroupSharedKey で共通鍵復号）
- リプライ / 引用表示
- 画像・動画の送受信（OBS 経由）
- スタンプ送信・表示（スタンプ連打対応）
- LINE 絵文字（emid）の表示
- リアクション送信・表示
- 既読送信（チャット長押し → "Mark as read"、またはローカルだけバッジ消し）
- 送信取消 — ただし、**先に取得済みのメッセージは中身を保持したまま "unsent" マークだけ付ける**

<img src="https://github.com/taka-4602/LINE-Windows-Android-App/blob/main/img/1.jpg?raw=true" width="70%"><br>


### 公式より見えるところ
- **既読者一覧** — "Read N" をタップすると「誰が読んだか」が名前で出る。`getMessageReadRange` がメンバーごとの既読位置を返すのを利用
- **未読者一覧** — 同じダイアログの下に「まだ読んでない人」も出る。グループの完全なメンバー名簿（`getChats` の `GroupExtra.memberMids`）と突き合わせてる
- **グループの完全名簿** — 発言したことがない人も含めて全員、作成者・招待中リストつき
- **公式アカウント分離** — フレンド一覧が「Friends」と「Official accounts」に分割（Contact field 34 の buddy フラグ）。公式アカウントの通知を切る設定あり
- **アカウント内部情報** — 自分のプロフィールに LINE ID・E2EE キー・証明書・セッション期限・作成日・スタンプ所持数
- **取り消しの検出** — 相手が unsend しても `UNSENT` フラグとして残り、先に掴んでいれば中身も残る
<img src="https://github.com/taka-4602/LINE-Windows-Android-App/blob/main/img/3.jpg?raw=true" width="70%">

### 他の機能
- フレンド追加 QR コード生成（`getUserTicket` → `line.me/R/ti/p/~{ticket}`、公式のマイQRと同形式）
- アバタータップで全画面表示＋ピンチズーム
- プロフィールタブ（自分のプロフィールへのショートカット）
- 知らない人の名前は MID 表示になるが、プロフィールや既読者リストを開くと自動で `getContacts` してキャッシュ → その場で実名に書き換わる
<img src="https://github.com/taka-4602/LINE-Windows-Android-App/blob/main/img/2.jpg?raw=true" width="70%">

## ポーリング
フォアグラウンドサービスが `sync` を定期実行（このアカウントではロングポールの `fetchOps` 系は「Invalid method name」で全部拒否されるので、実質ショートポール）。間隔は Settings で全部いじれる：

- ショートポール間隔（既定 5秒）— 実際の受信周期
- フォールバックチェック（10秒）— poll 全滅時の迂回路
- セーフティネット（25秒）— 「静かに死んだ」poll を検出する revision 比較
- 開いてるチャットの追加更新（3秒）
- バックグラウンド低速化（30秒）— 画面が消えてる間はリクエストを撃つループの下限。通知はその分遅れる。0にすると従来通り

エラーが出たら赤い帯が出るけど、次のチェックが成功すれば消える

## 免責
もちろん非公式クライアントなので LINE の利用規約とは無関係に自己責任で。  

## わかってる制限
- カバー画像は取れない — Timeline/MyHome API が副端末トークンを全部拒否する
- オープンチャット非対応  

ログインは `legy-jp.line-apps.com` への Thrift POST で、`X-Line-Application: DESKTOPWIN\t26.6.0.4004\tWINDOWS\t10.0.26200-11NT` を名乗る。LINE は副端末を同時1セッションしか許さないので、別の場所でログインすると、また別の場所のトークンは死ぬ

## その他
前回のLINE Chrome Android Appからだいぶパワーアップした、というか、最近のAgentがヤバすぎる  
もう人間はプロジェクトの概要だけ決めたらコーディングしなくてよくなったし、ニートと言っても過言ではない  
今回手伝ってくれたのはDevin SWE-2です (前回はClaude Sonnet4.6)  
今回も1部 [CHRLINE](https://github.com/DeachSword/CHRLINE) を参考にさせていただきました、ここに感謝申し上げます
## コンタクト  
Discord サーバー / https://discord.gg/2vSnNuRmQ6  
Discord ユーザー名 / .taka.  

## 配布用 APK のビルド

メンテナーは GitHub の `release` Environment に既存の署名鍵（Base64 の `KEYSTORE_BASE64`）、鍵の別名（`KEY_ALIAS`）、パスワード（`STORE_PASSWORD` と `KEY_PASSWORD`）を登録する。既存のインストールを更新するには同じ署名鍵を使う。

`v` または `apk` で始まる新しいタグを push すると、そのコミットでテストとビルドを実行し、署名・検証した APK と SHA-256 を下書きリリースに添付する。公開前に署名証明書とタグを確認する。ダウンロードした APK のビルド元は `gh attestation verify LINE_WNT.apk --repo taka-4602/LINE-Windows-Android-App` で確認できる。
