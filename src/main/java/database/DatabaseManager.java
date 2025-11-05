package database;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * データベース接続とテーブル管理を行うクラス
 *
 * <p>SQLiteデータベースへの接続、テーブル作成、接続管理を担当します。
 * シングルトンパターンで実装されており、アプリケーション全体で1つの接続プールを共有します。</p>
 *
 * <h2>主な機能</h2>
 * <ul>
 *   <li>データベース接続の取得と管理</li>
 *   <li>テーブルの自動作成（初回起動時）</li>
 *   <li>接続のクローズ処理</li>
 * </ul>
 *
 * <h2>使用例</h2>
 * <pre>{@code
 * // データベース接続の取得
 * try (Connection conn = DatabaseManager.getConnection()) {
 *     // SQLクエリの実行
 * }
 *
 * // テーブルの初期化
 * DatabaseManager.initializeTables();
 * }</pre>
 *
 * @author Nana Tsukumo
 * @version 2.0.0
 * @since 2.0.0
 */
public class DatabaseManager {

    /**
     * ロガーインスタンス
     */
    private static final Logger logger = LoggerFactory.getLogger(DatabaseManager.class);

    /**
     * データベースファイルのパス
     * 環境変数DB_PATHで上書き可能、デフォルトは "narou_trends.db"
     */
    private static final String DB_PATH = System.getProperty("DB_PATH", "narou_trends.db");

    /**
     * JDBC接続URL
     */
    private static final String JDBC_URL = "jdbc:sqlite:" + DB_PATH;

    /**
     * プライベートコンストラクタ（シングルトンパターン）
     */
    private DatabaseManager() {
        // インスタンス化を防ぐ
    }

    /**
     * データベース接続を取得します
     *
     * <p>SQLiteデータベースへの新しい接続を返します。
     * 使用後は必ずcloseしてください（try-with-resources推奨）。</p>
     *
     * @return データベース接続
     * @throws SQLException データベース接続に失敗した場合
     */
    public static Connection getConnection() throws SQLException {
        try {
            // SQLite JDBCドライバの明示的ロード（一部環境で必要）
            Class.forName("org.sqlite.JDBC");
            Connection conn = DriverManager.getConnection(JDBC_URL);
            logger.debug("データベース接続を確立しました: {}", DB_PATH);
            return conn;
        } catch (ClassNotFoundException e) {
            logger.error("SQLite JDBCドライバが見つかりません", e);
            throw new SQLException("SQLite JDBCドライバのロードに失敗しました", e);
        }
    }

    /**
     * テーブルを初期化します
     *
     * <p>keywordsテーブルとupdate_historyテーブルを作成します。
     * テーブルが既に存在する場合は何もしません。</p>
     *
     * <h3>テーブル構造</h3>
     * <h4>keywords テーブル</h4>
     * <ul>
     *   <li>id: 主キー（自動採番）</li>
     *   <li>genre: ジャンル名（例: "COMPREHENSIVE", "FANTASY_HIGH"）</li>
     *   <li>period: 期間（例: "DAILY_POINT", "WEEKLY_POINT"）</li>
     *   <li>keyword: キーワード名</li>
     *   <li>quantity: 出現回数</li>
     *   <li>updated_at: 最終更新日時（YYYY-MM-DD HH:MM:SS形式）</li>
     * </ul>
     *
     * <h4>update_history テーブル</h4>
     * <ul>
     *   <li>id: 主キー（自動採番）</li>
     *   <li>update_time: 更新日時</li>
     *   <li>duration_seconds: 処理時間（秒）</li>
     *   <li>genre_count: 更新したジャンル数</li>
     * </ul>
     *
     * @throws SQLException テーブル作成に失敗した場合
     */
    public static void initializeTables() throws SQLException {
        logger.info("データベーステーブルを初期化します");

        // keywordsテーブル作成SQL
        String createKeywordsTable = """
            CREATE TABLE IF NOT EXISTS keywords (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                genre TEXT NOT NULL,
                period TEXT NOT NULL,
                keyword TEXT NOT NULL,
                quantity INTEGER NOT NULL DEFAULT 0,
                updated_at TEXT NOT NULL,
                UNIQUE(genre, period, keyword)
            )
            """;

        // update_historyテーブル作成SQL
        String createHistoryTable = """
            CREATE TABLE IF NOT EXISTS update_history (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                update_time TEXT NOT NULL,
                duration_seconds INTEGER NOT NULL,
                genre_count INTEGER NOT NULL DEFAULT 0
            )
            """;

        // インデックス作成SQL（検索パフォーマンス向上のため）
        String createKeywordIndex = """
            CREATE INDEX IF NOT EXISTS idx_keywords_genre_period
            ON keywords(genre, period)
            """;

        try (Connection conn = getConnection();
             Statement stmt = conn.createStatement()) {

            // テーブル作成
            stmt.execute(createKeywordsTable);
            logger.info("keywordsテーブルを作成しました（既存の場合はスキップ）");

            stmt.execute(createHistoryTable);
            logger.info("update_historyテーブルを作成しました（既存の場合はスキップ）");

            // インデックス作成
            stmt.execute(createKeywordIndex);
            logger.info("インデックスを作成しました（既存の場合はスキップ）");

        } catch (SQLException e) {
            logger.error("テーブル初期化に失敗しました", e);
            throw e;
        }
    }

    /**
     * データベースの健全性をチェックします
     *
     * <p>データベースへの接続が正常に行えるかを確認します。</p>
     *
     * @return 接続成功時はtrue、失敗時はfalse
     */
    public static boolean checkConnection() {
        try (Connection conn = getConnection()) {
            logger.info("データベース接続チェック: 成功");
            return conn != null && !conn.isClosed();
        } catch (SQLException e) {
            logger.error("データベース接続チェック: 失敗", e);
            return false;
        }
    }
}
