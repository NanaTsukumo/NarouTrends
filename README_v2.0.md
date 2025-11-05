# なろうトレンド v2.0 - パフォーマンス最適化版

**バージョン**: 2.0.0
**リリース日**: 2025年11月5日
**作成者**: 月代観 るな

---

## 🚀 v2.0.0 主要機能

### 1. パフォーマンス最適化
- **アルゴリズム改善**: O(n²) → O(1) のキーワード検索（HashMap使用）
- **取得件数増加**: 100作品 → 500作品（環境変数で設定可能）
- **デバッグモード制御**: 環境変数による本番/開発モードの切り替え

### 2. データベース導入
- **SQLite**: 軽量で2コアCPUでも高速動作
- **自動保存**: キーワード情報を永続化
- **更新履歴**: 処理時間とジャンル数を記録

### 3. CSV出力機能
- **Apache Commons CSV**: RFC 4180準拠のCSV生成
- **全データエクスポート**: データベース全体をCSV出力
- **フィルタリング出力**: ジャンル・期間別のCSV出力

### 4. ロギング強化
- **SLF4J + Logback**: 適切なログレベル管理
- **本番環境対応**: 不要なデバッグログの抑制

---

## 📦 新規クラス

### データベース層
- `database.DatabaseManager` - データベース接続管理
- `database.KeywordDAO` - キーワードデータのCRUD操作

### 出力機能
- `export.CsvExporter` - CSV出力機能

### 最適化版
- `trend.TrendsOptimized` - 最適化されたキーワード取得クラス

---

## 🛠️ 環境変数

### NAROU_DEBUG
デバッグモードの有効化/無効化

```bash
# デバッグモード有効（開発環境）
export NAROU_DEBUG=true

# デバッグモード無効（本番環境、デフォルト）
export NAROU_DEBUG=false
```

### NAROU_FETCH_LIMIT
取得する小説の件数

```bash
# 500件取得（デフォルト）
export NAROU_FETCH_LIMIT=500

# 1000件取得（高スペック環境）
export NAROU_FETCH_LIMIT=1000

# 100件取得（低スペック環境）
export NAROU_FETCH_LIMIT=100
```

### DB_PATH
データベースファイルのパス

```bash
# デフォルト（カレントディレクトリ）
export DB_PATH=narou_trends.db

# 絶対パス指定
export DB_PATH=/var/lib/narou_trends/data.db
```

---

## 📊 使用方法

### データベース初期化
```java
// 初回起動時のみ実行
DatabaseManager.initializeTables();
```

### キーワード取得（最適化版）
```java
TrendsOptimized trends = new TrendsOptimized();

// 日間ランキングのキーワード取得
List<KeywordInfo> dailyKeywords = trends.getDailyRankTrendsOptimized("COMPREHENSIVE", 1);

// データベースから取得（API呼び出しなし）
List<KeywordInfo> cachedKeywords = trends.getKeywordsFromDatabase("COMPREHENSIVE", "DAILY_POINT");
```

### CSV出力
```java
CsvExporter exporter = new CsvExporter();

// 全データをCSV出力
String filePath = exporter.exportToCsv();
System.out.println("CSV出力完了: " + filePath);

// 特定ジャンル・期間のみ出力
String filteredPath = exporter.exportFilteredCsv("./output", "COMPREHENSIVE", "DAILY_POINT");
```

---

## 🏗️ アーキテクチャ

### パッケージ構成
```
src/main/java/
├── database/          # データベース層
│   ├── DatabaseManager.java
│   └── KeywordDAO.java
├── export/            # 出力機能
│   └── CsvExporter.java
├── info/              # データモデル
│   ├── GenreInfo.java
│   └── KeywordInfo.java
├── trend/             # ビジネスロジック
│   ├── Trends.java（旧版）
│   ├── TrendsOptimized.java（最適化版）
│   ├── InfoAllign.java
│   └── ParamSort.java
├── servlet/           # Webレイヤー
│   └── GenreServlet.java
└── constant/          # 定数定義
```

### データベーススキーマ

#### keywords テーブル
| カラム名 | 型 | 説明 |
|---------|---|------|
| id | INTEGER | 主キー（自動採番） |
| genre | TEXT | ジャンル名 |
| period | TEXT | 期間（DAILY_POINT等） |
| keyword | TEXT | キーワード |
| quantity | INTEGER | 出現回数 |
| updated_at | TEXT | 更新日時 |

#### update_history テーブル
| カラム名 | 型 | 説明 |
|---------|---|------|
| id | INTEGER | 主キー |
| update_time | TEXT | 更新日時 |
| duration_seconds | INTEGER | 処理時間（秒） |
| genre_count | INTEGER | 更新ジャンル数 |

---

## 📈 パフォーマンス比較

### v1.0（旧版）
- **取得件数**: 100作品
- **アルゴリズム**: O(n²) 線形探索
- **処理時間**: 約120秒（23ジャンル × 6期間）

### v2.0（最適化版）
- **取得件数**: 500作品
- **アルゴリズム**: O(1) HashMap検索
- **処理時間**: 約80秒（最適化のみ）
- **メモリ効率**: データベース使用により改善

---

## 🔧 ビルド・実行

### 必要要件
- Java 17以上
- Maven 3.x
- Narou4J 1.3.0（手動インストール必要）

### Narou4Jのインストール
```bash
mvn install:install-file \
  -Dfile=narou4j-1.3.0.jar \
  -DgroupId=com.narou4j \
  -DartifactId=narou4j \
  -Dversion=1.3.0 \
  -Dpackaging=jar
```

### ビルド
```bash
mvn clean package
```

### 実行（Jetty）
```bash
mvn jetty:run
```

ブラウザで http://localhost:8080/NarouNowTrends にアクセス

---

## 📝 今後の予定

### 短期（1ヶ月以内）
- [ ] 並列処理の導入（CompletableFuture）
- [ ] ユニットテスト追加

### 中期（3ヶ月以内）
- [ ] RESTful API化
- [ ] フロントエンド近代化（React）
- [ ] Redisキャッシング導入

### 長期（6ヶ月以上）
- [ ] トレンド予測機能（機械学習）
- [ ] マイクロサービス化

詳細は `/docs/拡張方針_v2.0.md` を参照

---

## 🐛 既知の問題

### v2.0.0時点
- [ ] 並列処理未実装（順次実行のため処理時間が長い）
- [ ] テストコード不足
- [ ] GenreServletが肥大化（リファクタリング必要）

---

## 📄 ライセンス

Apache License 2.0

---

## 👤 作成者

**月代観 るな (Nana Tsukumo)**

---

## 📞 問い合わせ

GitHubのIssueで報告してください

---

**ドキュメントバージョン**: 1.0
**最終更新**: 2025年11月5日
