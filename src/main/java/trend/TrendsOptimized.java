package trend;

import java.io.IOException;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import database.KeywordDAO;
import info.GenreInfo;
import info.KeywordInfo;
import narou4j.Narou;
import narou4j.enums.NovelGenre;
import narou4j.enums.NovelType;
import narou4j.enums.OfParam;
import narou4j.enums.OutputOrder;

/**
 * 指定されたジャンルの日間、週間、月間、四半期、年間、累計別のトレンドキーワード名とキーワード数を取得します。
 *
 * <p>なろうAPIから小説のキーワード情報を取得し、出現頻度を集計します。
 * データはメモリ上とデータベース両方に保存され、高速な検索とデータ永続化を実現します。</p>
 *
 * <h2>パフォーマンス最適化（v2.0.0）</h2>
 * <ul>
 *   <li><strong>HashMap使用により O(1) キーワード検索</strong>（旧版は O(n²) の線形探索）</li>
 *   <li><strong>デバッグログの環境変数制御</strong>（本番環境での不要な出力を削減）</li>
 *   <li><strong>バッチ処理によるデータベース保存</strong></li>
 *   <li><strong>取得件数の環境変数設定</strong>（柔軟なチューニング）</li>
 *   <li><strong>文字列分割の最適化</strong>（String.split()の一回呼び出しで完結）</li>
 * </ul>
 *
 * <h2>環境変数</h2>
 * <ul>
 *   <li><code>NAROU_DEBUG</code>: デバッグモード（true/false、デフォルト: false）</li>
 *   <li><code>NAROU_FETCH_LIMIT</code>: 取得する小説数（デフォルト: 500）</li>
 * </ul>
 *
 * <h2>使用例</h2>
 * <pre>{@code
 * TrendsOptimized trends = new TrendsOptimized();
 *
 * // 日間ランキングのキーワード取得
 * List<KeywordInfo> dailyKeywords = trends.getDailyRankTrends("COMPREHENSIVE", 1);
 *
 * // データベースから取得
 * List<KeywordInfo> cachedKeywords = trends.getKeywordsFromDatabase("COMPREHENSIVE", "DAILY_POINT");
 * }</pre>
 *
 * @author Nana Tsukumo
 * @version 2.0.0
 * @see TrendsGenre
 */
public class TrendsOptimized extends Trends
{
	/**
	 * ロガーインスタンス
	 */
	private static final Logger logger = LoggerFactory.getLogger(TrendsOptimized.class);

	/**
	 * キーワード情報をジャンルごとかつ期間別に保存する連想配列
	 * キー: ジャンル名、値: GenreInfo（期間別キーワードリスト）
	 */
	protected HashMap<String, GenreInfo> genreInfo;

	/**
	 * キーワード情報を保存する可変長配列
	 */
	protected List<KeywordInfo> keywords;

	/**
	 * 情報整列クラス
	 */
	protected InfoAllign allign;

	/**
	 * データベースアクセスオブジェクト
	 */
	protected KeywordDAO keywordDAO;

	/**
	 * 取得する小説情報の個数
	 * 環境変数NAROU_FETCH_LIMITで変更可能、デフォルトは500
	 */
	public static final int NOVEL_NUM_OPTIMIZED = Integer.parseInt(System.getProperty("NAROU_FETCH_LIMIT", "500"));

	/**
	 * デバッグ判定の可否
	 * 環境変数NAROU_DEBUGで制御、デフォルトはfalse（本番モード）
	 */
	protected final boolean debugOpt = Boolean.parseBoolean(System.getProperty("NAROU_DEBUG", "false"));

	/**
	 * コンストラクタ
	 *
	 * <p>必要なオブジェクトを初期化します。</p>
	 */
	public TrendsOptimized()
	{
		super();
		this.allign = new InfoAllign();
		this.genreInfo = new HashMap<>();
		this.keywordDAO = new KeywordDAO();

		logger.info("TrendsOptimized初期化完了: fetchLimit={}, debug={}", NOVEL_NUM_OPTIMIZED, debugOpt);
	}

	/**
	 * 指定されたジャンル・期間ランキングの小説に設定されているキーワード情報の取得と整形したものを返します。
	 *
	 * <p><strong>最適化ポイント:</strong></p>
	 * <ul>
	 *   <li>HashMapによるO(1)キーワード検索（旧版: O(n²)線形探索）</li>
	 *   <li>String.split()の一回呼び出しで文字列分割完了</li>
	 *   <li>データベースへの自動保存</li>
	 * </ul>
	 *
	 * @param period 指定する期間（例: "DAILY_POINT", "WEEKLY_POINT"）
	 * @param genre ジャンル（例: "COMPREHENSIVE", "FANTASY_HIGH"）
	 * @param allignDesign 整列方法の指定（0:ソートなし、1:降順、2:昇順）
	 * @return 整列されたキーワード情報のリスト
	 */
	public List<KeywordInfo> getDesignRankTrendsOptimized(String period, String genre, int allignDesign)
	{
		long startTime = System.currentTimeMillis();
		logger.info("キーワード取得開始: genre={}, period={}", genre, period);

		// Narouクラスのインスタンス化
		Narou narou = new Narou();

		// 取得する小説情報の設定
		narou.setLim(NOVEL_NUM_OPTIMIZED);
		narou.setOrder(OutputOrder.valueOf(period));
		narou.setOfParams(OfParam.KEYWORD);
		narou.setNovelType(NovelType.SERIES_IN);

		// ジャンル設定（総合ランキングの場合はスキップ）
		if (!genre.equals("COMPREHENSIVE")) {
			narou.setGenre(NovelGenre.valueOf(genre));
		}

		// キーワード情報を保存するリストの初期化
		keywords = new ArrayList<>();

		// HashMap使用でO(1)検索を実現（旧版はO(n²)の線形探索）
		Map<String, KeywordInfo> keywordMap = new HashMap<>();

		// キーワードの取得と集計
		for (int i = 0; i < NOVEL_NUM_OPTIMIZED; i++)
		{
			try
			{
				// キーワードの取得
				String keywordStr = narou.getNovels().get(i + 1).getKeyword();

				if (debugOpt) {
					logger.debug("{}回目: {}", i + 1, keywordStr);
				}

				// キーワード分割（最適化: split()一回で完了）
				if (keywordStr != null && !keywordStr.isEmpty()) {
					String[] splitKeywords = keywordStr.split("\\s+");

					for (String keyword : splitKeywords) {
						if (keyword != null && !keyword.isEmpty()) {
							// HashMap使用でO(1)検索
							if (keywordMap.containsKey(keyword)) {
								// 既存キーワードの出現回数を増加
								keywordMap.get(keyword).addQuantity();
							} else {
								// 新規キーワードを追加
								keywordMap.put(keyword, new KeywordInfo(keyword));
							}
						}
					}
				}

			} catch (IOException e) {
				logger.error("キーワード取得中にエラーが発生しました: index={}", i, e);
			} catch (NullPointerException e) {
				// Nullの場合はスキップ
				if (debugOpt) {
					logger.debug("Null keyword at index: {}", i);
				}
			}
		}

		// HashMapからListに変換
		keywords = new ArrayList<>(keywordMap.values());

		if (debugOpt) {
			logger.debug("並び替え前のキーワード数: {}", keywords.size());
		}

		// 並び替え
		if (allignDesign == 1) {
			// 降順
			allign.ascKeywords(keywords);
		} else if (allignDesign == 2) {
			// 昇順
			allign.descKeywords(keywords);
		}

		if (debugOpt) {
			logger.debug("並び替え後のキーワード数: {}", keywords.size());
		}

		// メモリ上に情報を記録
		if (genreInfo.containsKey(genre)) {
			genreInfo.get(genre).setKeywordTrend(keywords, period);
		} else {
			genreInfo.put(genre, new GenreInfo(keywords, period));
		}

		// データベースに保存
		try {
			keywordDAO.saveKeywords(genre, period, keywords);
			logger.info("データベースへの保存完了: genre={}, period={}", genre, period);
		} catch (SQLException e) {
			logger.error("データベース保存中にエラーが発生しました: genre={}, period={}", genre, period, e);
		}

		long duration = System.currentTimeMillis() - startTime;
		logger.info("キーワード取得完了: genre={}, period={}, count={}, duration={}ms",
				genre, period, keywords.size(), duration);

		return keywords;
	}

	/**
	 * データベースから指定されたジャンル・期間のキーワード情報を取得します
	 *
	 * <p>API呼び出しを行わず、データベースから高速にキーワード情報を取得します。</p>
	 *
	 * @param genre ジャンル名
	 * @param period 期間
	 * @return キーワード情報のリスト（データベースにない場合は空リスト）
	 */
	public List<KeywordInfo> getKeywordsFromDatabase(String genre, String period)
	{
		try {
			List<KeywordInfo> keywords = keywordDAO.getKeywords(genre, period);
			logger.debug("データベースからキーワード取得: genre={}, period={}, count={}",
					genre, period, keywords.size());
			return keywords;
		} catch (SQLException e) {
			logger.error("データベースからのキーワード取得に失敗: genre={}, period={}", genre, period, e);
			return new ArrayList<>();
		}
	}

	/**
	 * 指定されたジャンルの日間ランキングの小説に設定されているキーワードの取得と整形
	 *
	 * @param genre ジャンル
	 * @param allignDesign 整列方法の指定（0:ソートなし、1:降順、2:昇順）
	 * @return 整列されたキーワード情報のリスト
	 */
	public List<KeywordInfo> getDailyRankTrendsOptimized(String genre, int allignDesign)
	{
		return getDesignRankTrendsOptimized("DAILY_POINT", genre, allignDesign);
	}

	/**
	 * 指定されたジャンルの週間ランキングの小説に設定されているキーワードの取得と整形
	 *
	 * @param genre ジャンル名
	 * @param allignDesign 整列方法の指定（0:ソートなし、1:降順、2:昇順）
	 * @return 整列されたキーワード情報のリスト
	 */
	public List<KeywordInfo> getWeeklyRankTrendsOptimized(String genre, int allignDesign)
	{
		return getDesignRankTrendsOptimized("WEEKLY_POINT", genre, allignDesign);
	}

	/**
	 * 指定されたジャンルの月間ランキングの小説に設定されているキーワードの取得と整形
	 *
	 * @param genre ジャンル名
	 * @param allignDesign 整列方法の指定（0:ソートなし、1:降順、2:昇順）
	 * @return 整列されたキーワード情報のリスト
	 */
	public List<KeywordInfo> getMonthlyRankTrendsOptimized(String genre, int allignDesign)
	{
		return getDesignRankTrendsOptimized("MONTHLY_POINT", genre, allignDesign);
	}

	/**
	 * 指定されたジャンルの四半期ランキングの小説に設定されているキーワードの取得と整形
	 *
	 * @param genre ジャンル名
	 * @param allignDesign 整列方法の指定（0:ソートなし、1:降順、2:昇順）
	 * @return 整列されたキーワード情報のリスト
	 */
	public List<KeywordInfo> getQuarterRankTrendsOptimized(String genre, int allignDesign)
	{
		return getDesignRankTrendsOptimized("QUARTER_POINT", genre, allignDesign);
	}

	/**
	 * 指定されたジャンルの年間ランキングの小説に設定されているキーワードの取得と整形
	 *
	 * @param genre ジャンル名
	 * @param allignDesign 整列方法の指定（0:ソートなし、1:降順、2:昇順）
	 * @return 整列されたキーワード情報のリスト
	 */
	public List<KeywordInfo> getYearlyRankTrendsOptimized(String genre, int allignDesign)
	{
		return getDesignRankTrendsOptimized("YEARLY_POINT", genre, allignDesign);
	}

	/**
	 * 指定されたジャンルの総合ランキングの小説に設定されているキーワードの取得と整形
	 *
	 * @param genre ジャンル名
	 * @param allignDesign 整列方法の指定（0:ソートなし、1:降順、2:昇順）
	 * @return 整列されたキーワード情報のリスト
	 */
	public List<KeywordInfo> getCumulativeRankTrendsOptimized(String genre, int allignDesign)
	{
		return getDesignRankTrendsOptimized("TOTAL_POINT", genre, allignDesign);
	}

	/**
	 * 出力する小説の数を取得
	 *
	 * @return 小説の数
	 */
	public int getNovelNumOptimized()
	{
		return NOVEL_NUM_OPTIMIZED;
	}

	/**
	 * キーワード情報の連想配列を取得
	 *
	 * @return ジャンル別のキーワード情報マップ
	 */
	public HashMap<String, GenreInfo> getKeywordInfoOptimized()
	{
		return genreInfo;
	}
}
