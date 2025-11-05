package export;

import java.io.FileWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVPrinter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import database.KeywordDAO;
import database.KeywordDAO.KeywordRecord;

/**
 * データベースのキーワード情報をCSVファイルに出力するクラス
 *
 * <p>データベースに保存されている全キーワード情報をCSV形式でエクスポートします。
 * Apache Commons CSVを使用し、RFC 4180準拠のCSVファイルを生成します。</p>
 *
 * <h2>出力仕様</h2>
 * <ul>
 *   <li>ファイル名: narou_keywords_YYYYMMDD_HHMMSS.csv</li>
 *   <li>文字エンコーディング: UTF-8（BOM付き）</li>
 *   <li>区切り文字: カンマ（,）</li>
 *   <li>ヘッダー: ジャンル,期間,キーワード,出現回数,更新日時</li>
 * </ul>
 *
 * <h2>使用例</h2>
 * <pre>{@code
 * CsvExporter exporter = new CsvExporter();
 *
 * // デフォルトディレクトリ（カレント）に出力
 * String filePath = exporter.exportToCsv();
 *
 * // 指定ディレクトリに出力
 * String customPath = exporter.exportToCsv("/path/to/output");
 * }</pre>
 *
 * @author Nana Tsukumo
 * @version 2.0.0
 * @since 2.0.0
 */
public class CsvExporter {

    /**
     * ロガーインスタンス
     */
    private static final Logger logger = LoggerFactory.getLogger(CsvExporter.class);

    /**
     * データアクセスオブジェクト
     */
    private final KeywordDAO keywordDAO;

    /**
     * ファイル名の日時フォーマッター
     */
    private static final DateTimeFormatter FILENAME_FORMATTER = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");

    /**
     * CSVヘッダー定義
     */
    private static final String[] CSV_HEADERS = {
        "ジャンル", "期間", "キーワード", "出現回数", "更新日時"
    };

    /**
     * コンストラクタ
     *
     * <p>KeywordDAOインスタンスを初期化します。</p>
     */
    public CsvExporter() {
        this.keywordDAO = new KeywordDAO();
    }

    /**
     * データベースの全キーワード情報をCSVファイルにエクスポートします
     *
     * <p>カレントディレクトリに日時付きのCSVファイルを出力します。
     * ファイル名例: narou_keywords_20250105_143022.csv</p>
     *
     * @return 出力したCSVファイルの絶対パス
     * @throws SQLException データベース読み取りエラー
     * @throws IOException CSV書き込みエラー
     */
    public String exportToCsv() throws SQLException, IOException {
        return exportToCsv(".");
    }

    /**
     * 指定ディレクトリにCSVファイルをエクスポートします
     *
     * <p>データベースから全キーワード情報を取得し、CSVファイルに書き込みます。
     * ディレクトリが存在しない場合は自動作成します。</p>
     *
     * @param outputDir 出力先ディレクトリパス
     * @return 出力したCSVファイルの絶対パス
     * @throws SQLException データベース読み取りエラー
     * @throws IOException CSV書き込みエラー
     */
    public String exportToCsv(String outputDir) throws SQLException, IOException {
        long startTime = System.currentTimeMillis();

        // 出力ディレクトリの作成（存在しない場合）
        Path dirPath = Paths.get(outputDir);
        if (!Files.exists(dirPath)) {
            Files.createDirectories(dirPath);
            logger.info("出力ディレクトリを作成しました: {}", dirPath.toAbsolutePath());
        }

        // ファイル名の生成
        String timestamp = LocalDateTime.now().format(FILENAME_FORMATTER);
        String filename = String.format("narou_keywords_%s.csv", timestamp);
        Path filePath = dirPath.resolve(filename);

        logger.info("CSV出力を開始します: {}", filePath.toAbsolutePath());

        // データベースから全キーワード取得
        List<KeywordRecord> records = keywordDAO.getAllKeywords();

        if (records.isEmpty()) {
            logger.warn("出力するキーワードデータがありません");
            throw new IllegalStateException("データベースにキーワード情報が存在しません");
        }

        // CSV書き込み
        try (FileWriter writer = new FileWriter(filePath.toFile(), java.nio.charset.StandardCharsets.UTF_8);
             CSVPrinter csvPrinter = new CSVPrinter(writer, CSVFormat.DEFAULT.builder()
                     .setHeader(CSV_HEADERS)
                     .build())) {

            // UTF-8 BOMの書き込み（Excelでの文字化け防止）
            writer.write('\ufeff');

            // データ行の書き込み
            for (KeywordRecord record : records) {
                csvPrinter.printRecord(
                    record.getGenre(),
                    record.getPeriod(),
                    record.getKeyword(),
                    record.getQuantity(),
                    record.getUpdatedAt()
                );
            }

            csvPrinter.flush();
        }

        long duration = System.currentTimeMillis() - startTime;
        logger.info("CSV出力完了: file={}, records={}, duration={}ms",
                filePath.toAbsolutePath(), records.size(), duration);

        return filePath.toAbsolutePath().toString();
    }

    /**
     * 指定されたジャンルと期間のデータのみをCSVエクスポートします
     *
     * <p>フィルタリングされたデータのみをCSV出力します。</p>
     *
     * @param outputDir 出力先ディレクトリ
     * @param genre ジャンル名（nullの場合は全ジャンル）
     * @param period 期間（nullの場合は全期間）
     * @return 出力したCSVファイルの絶対パス
     * @throws SQLException データベース読み取りエラー
     * @throws IOException CSV書き込みエラー
     */
    public String exportFilteredCsv(String outputDir, String genre, String period) throws SQLException, IOException {
        long startTime = System.currentTimeMillis();

        // 出力ディレクトリの作成
        Path dirPath = Paths.get(outputDir);
        if (!Files.exists(dirPath)) {
            Files.createDirectories(dirPath);
        }

        // ファイル名の生成
        String timestamp = LocalDateTime.now().format(FILENAME_FORMATTER);
        String filename = String.format("narou_keywords_%s_%s_%s.csv",
                genre != null ? genre : "all",
                period != null ? period : "all",
                timestamp);
        Path filePath = dirPath.resolve(filename);

        logger.info("フィルタ付きCSV出力を開始します: genre={}, period={}, file={}",
                genre, period, filePath.toAbsolutePath());

        // データ取得とフィルタリング
        List<KeywordRecord> allRecords = keywordDAO.getAllKeywords();
        List<KeywordRecord> filteredRecords = allRecords.stream()
                .filter(r -> (genre == null || r.getGenre().equals(genre)))
                .filter(r -> (period == null || r.getPeriod().equals(period)))
                .toList();

        if (filteredRecords.isEmpty()) {
            logger.warn("フィルタ条件に一致するデータがありません");
            throw new IllegalStateException("指定条件に一致するキーワード情報が存在しません");
        }

        // CSV書き込み
        try (FileWriter writer = new FileWriter(filePath.toFile(), java.nio.charset.StandardCharsets.UTF_8);
             CSVPrinter csvPrinter = new CSVPrinter(writer, CSVFormat.DEFAULT.builder()
                     .setHeader(CSV_HEADERS)
                     .build())) {

            writer.write('\ufeff'); // UTF-8 BOM

            for (KeywordRecord record : filteredRecords) {
                csvPrinter.printRecord(
                    record.getGenre(),
                    record.getPeriod(),
                    record.getKeyword(),
                    record.getQuantity(),
                    record.getUpdatedAt()
                );
            }

            csvPrinter.flush();
        }

        long duration = System.currentTimeMillis() - startTime;
        logger.info("フィルタ付きCSV出力完了: records={}, duration={}ms",
                filteredRecords.size(), duration);

        return filePath.toAbsolutePath().toString();
    }
}
