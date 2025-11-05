package database;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import info.KeywordInfo;

/**
 * キーワード情報のデータベース操作を行うDAOクラス
 *
 * <p>キーワードデータのCRUD（作成・読み取り・更新・削除）操作を提供します。
 * バッチ挿入による高速化、トランザクション管理、エラーハンドリングを実装しています。</p>
 *
 * <h2>主な機能</h2>
 * <ul>
 *   <li>キーワードの一括保存（バッチ処理で高速化）</li>
 *   <li>ジャンル・期間別のキーワード取得</li>
 *   <li>古いデータの削除</li>
 *   <li>全データの取得</li>
 * </ul>
 *
 * <h2>使用例</h2>
 * <pre>{@code
 * KeywordDAO dao = new KeywordDAO();
 *
 * // キーワードの保存
 * List<KeywordInfo> keywords = ...;
 * dao.saveKeywords("COMPREHENSIVE", "DAILY_POINT", keywords);
 *
 * // キーワードの取得
 * List<KeywordInfo> results = dao.getKeywords("COMPREHENSIVE", "DAILY_POINT");
 * }</pre>
 *
 * @author Nana Tsukumo
 * @version 2.0.0
 * @since 2.0.0
 */
public class KeywordDAO {

    /**
     * ロガーインスタンス
     */
    private static final Logger logger = LoggerFactory.getLogger(KeywordDAO.class);

    /**
     * 日時フォーマッター（YYYY-MM-DD HH:MM:SS形式）
     */
    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /**
     * キーワード情報をデータベースに保存します
     *
     * <p>指定されたジャンルと期間のキーワード情報を一括保存します。
     * 既存のデータは削除され、新しいデータで置き換えられます（UPSERT動作）。
     * バッチ処理により高速化されています。</p>
     *
     * @param genre ジャンル名（例: "COMPREHENSIVE", "FANTASY_HIGH"）
     * @param period 期間（例: "DAILY_POINT", "WEEKLY_POINT"）
     * @param keywords 保存するキーワードリスト
     * @throws SQLException データベース操作に失敗した場合
     */
    public void saveKeywords(String genre, String period, List<KeywordInfo> keywords) throws SQLException {
        if (keywords == null || keywords.isEmpty()) {
            logger.warn("保存するキーワードが空です: genre={}, period={}", genre, period);
            return;
        }

        String deleteSql = "DELETE FROM keywords WHERE genre = ? AND period = ?";
        String insertSql = """
            INSERT INTO keywords (genre, period, keyword, quantity, updated_at)
            VALUES (?, ?, ?, ?, ?)
            """;

        long startTime = System.currentTimeMillis();

        try (Connection conn = DatabaseManager.getConnection()) {
            // トランザクション開始（自動コミット無効化）
            conn.setAutoCommit(false);

            try (PreparedStatement deleteStmt = conn.prepareStatement(deleteSql);
                 PreparedStatement insertStmt = conn.prepareStatement(insertSql)) {

                // 既存データの削除
                deleteStmt.setString(1, genre);
                deleteStmt.setString(2, period);
                int deletedCount = deleteStmt.executeUpdate();
                logger.debug("既存データを削除しました: {} 件", deletedCount);

                // 新規データの挿入（バッチ処理）
                String currentTime = LocalDateTime.now().format(DATE_FORMATTER);

                for (KeywordInfo keyword : keywords) {
                    insertStmt.setString(1, genre);
                    insertStmt.setString(2, period);
                    insertStmt.setString(3, keyword.getKeyword());
                    insertStmt.setInt(4, keyword.getQuantity());
                    insertStmt.setString(5, currentTime);
                    insertStmt.addBatch();
                }

                int[] results = insertStmt.executeBatch();
                conn.commit();

                long duration = System.currentTimeMillis() - startTime;
                logger.info("キーワード保存完了: genre={}, period={}, count={}, duration={}ms",
                        genre, period, results.length, duration);

            } catch (SQLException e) {
                conn.rollback();
                logger.error("キーワード保存中にエラーが発生しました: genre={}, period={}", genre, period, e);
                throw e;
            } finally {
                conn.setAutoCommit(true);
            }
        }
    }

    /**
     * 指定されたジャンルと期間のキーワード情報を取得します
     *
     * <p>データベースから該当するキーワード情報を出現回数の降順で取得します。</p>
     *
     * @param genre ジャンル名
     * @param period 期間
     * @return キーワード情報のリスト（出現回数降順）
     * @throws SQLException データベース操作に失敗した場合
     */
    public List<KeywordInfo> getKeywords(String genre, String period) throws SQLException {
        String sql = """
            SELECT keyword, quantity
            FROM keywords
            WHERE genre = ? AND period = ?
            ORDER BY quantity DESC, keyword ASC
            """;

        List<KeywordInfo> keywords = new ArrayList<>();

        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {

            stmt.setString(1, genre);
            stmt.setString(2, period);

            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    String keyword = rs.getString("keyword");
                    int quantity = rs.getInt("quantity");

                    KeywordInfo info = new KeywordInfo(keyword);
                    // quantityを設定（KeywordInfoのコンストラクタは1で初期化されるため、setterで上書き）
                    info.setQuantity(quantity);
                    keywords.add(info);
                }
            }

            logger.debug("キーワード取得完了: genre={}, period={}, count={}",
                    genre, period, keywords.size());
        }

        return keywords;
    }

    /**
     * 全てのキーワード情報を取得します
     *
     * <p>データベース内の全キーワード情報をCSV出力用に取得します。</p>
     *
     * @return 全キーワード情報のリスト
     * @throws SQLException データベース操作に失敗した場合
     */
    public List<KeywordRecord> getAllKeywords() throws SQLException {
        String sql = """
            SELECT genre, period, keyword, quantity, updated_at
            FROM keywords
            ORDER BY genre, period, quantity DESC
            """;

        List<KeywordRecord> records = new ArrayList<>();

        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql);
             ResultSet rs = stmt.executeQuery()) {

            while (rs.next()) {
                KeywordRecord record = new KeywordRecord(
                    rs.getString("genre"),
                    rs.getString("period"),
                    rs.getString("keyword"),
                    rs.getInt("quantity"),
                    rs.getString("updated_at")
                );
                records.add(record);
            }

            logger.info("全キーワード取得完了: count={}", records.size());
        }

        return records;
    }

    /**
     * 指定された日数より古いキーワード情報を削除します
     *
     * <p>古いデータを削除してデータベースサイズを抑制します。</p>
     *
     * @param daysToKeep 保持する日数
     * @return 削除した件数
     * @throws SQLException データベース操作に失敗した場合
     */
    public int deleteOldKeywords(int daysToKeep) throws SQLException {
        String sql = """
            DELETE FROM keywords
            WHERE updated_at < datetime('now', '-' || ? || ' days')
            """;

        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {

            stmt.setInt(1, daysToKeep);
            int deletedCount = stmt.executeUpdate();

            logger.info("古いキーワードを削除しました: {} 件 ({}日以前のデータ)", deletedCount, daysToKeep);
            return deletedCount;
        }
    }

    /**
     * 更新履歴を記録します
     *
     * <p>キーワード更新処理の実行履歴をupdate_historyテーブルに保存します。</p>
     *
     * @param durationSeconds 処理時間（秒）
     * @param genreCount 更新したジャンル数
     * @throws SQLException データベース操作に失敗した場合
     */
    public void saveUpdateHistory(long durationSeconds, int genreCount) throws SQLException {
        String sql = """
            INSERT INTO update_history (update_time, duration_seconds, genre_count)
            VALUES (?, ?, ?)
            """;

        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {

            stmt.setString(1, LocalDateTime.now().format(DATE_FORMATTER));
            stmt.setLong(2, durationSeconds);
            stmt.setInt(3, genreCount);
            stmt.executeUpdate();

            logger.info("更新履歴を記録しました: duration={}秒, genres={}", durationSeconds, genreCount);
        }
    }

    /**
     * キーワードレコードを表すクラス
     *
     * <p>CSV出力やデータ転送用の完全なキーワード情報を保持します。</p>
     */
    public static class KeywordRecord {
        /** ジャンル名 */
        private final String genre;
        /** 期間 */
        private final String period;
        /** キーワード */
        private final String keyword;
        /** 出現回数 */
        private final int quantity;
        /** 更新日時 */
        private final String updatedAt;

        /**
         * キーワードレコードを構築します
         *
         * @param genre ジャンル名
         * @param period 期間
         * @param keyword キーワード
         * @param quantity 出現回数
         * @param updatedAt 更新日時
         */
        public KeywordRecord(String genre, String period, String keyword, int quantity, String updatedAt) {
            this.genre = genre;
            this.period = period;
            this.keyword = keyword;
            this.quantity = quantity;
            this.updatedAt = updatedAt;
        }

        /** @return ジャンル名 */
        public String getGenre() { return genre; }
        /** @return 期間 */
        public String getPeriod() { return period; }
        /** @return キーワード */
        public String getKeyword() { return keyword; }
        /** @return 出現回数 */
        public int getQuantity() { return quantity; }
        /** @return 更新日時 */
        public String getUpdatedAt() { return updatedAt; }
    }
}
