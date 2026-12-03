package com.waxilo.marketmonitor.data.local.room

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface TickerDao {

    @Upsert
    suspend fun upsertAll(items: List<TickerEntity>)

    @Query("SELECT * FROM ticker WHERE market = :market")
    fun observeMarket(market: String): Flow<List<TickerEntity>>

    @Query("SELECT * FROM ticker WHERE market = :market AND symbol = :symbol")
    fun observeOne(market: String, symbol: String): Flow<TickerEntity?>

    @Query("SELECT * FROM ticker WHERE market = :market AND symbol = :symbol")
    suspend fun findOne(market: String, symbol: String): TickerEntity?

    /** 缓存新鲜度判定（超过阈值即标记「离线数据」）。 */
    @Query("SELECT updatedAt FROM ticker WHERE market = :market ORDER BY updatedAt DESC LIMIT 1")
    suspend fun lastUpdatedAt(market: String): Long?

    @Query("DELETE FROM ticker WHERE market = :market")
    suspend fun clear(market: String)
}

@Dao
interface InstrumentDao {

    @Upsert
    suspend fun upsertAll(items: List<InstrumentEntity>)

    @Query("SELECT * FROM instrument WHERE market = :market ORDER BY symbol ASC")
    fun observeMarket(market: String): Flow<List<InstrumentEntity>>

    @Query("SELECT * FROM instrument WHERE market = :market AND symbol = :symbol")
    suspend fun findOne(market: String, symbol: String): InstrumentEntity?

    @Query("SELECT COUNT(*) FROM instrument WHERE market = :market")
    suspend fun count(market: String): Int

    /** 最近一次清单同步的时间戳；没有数据时为 null。 */
    @Query("SELECT MAX(syncedAt) FROM instrument WHERE market = :market")
    suspend fun latestSyncedAt(market: String): Long?

    /** 下架标的清理：本轮同步时间戳早于上次同步即视为已消失。 */
    @Query("DELETE FROM instrument WHERE market = :market AND syncedAt < :before")
    suspend fun deleteStale(market: String, before: Long)

    /** 切换合约行情接口时整市场清空：不同盘口的交易对清单不可混用。 */
    @Query("DELETE FROM instrument WHERE market = :market")
    suspend fun clear(market: String)
}

@Dao
interface KlineDao {

    @Upsert
    suspend fun upsertAll(items: List<KlineEntity>)

    @Query(
        """
        SELECT * FROM kline
        WHERE market = :market AND symbol = :symbol AND intervalKey = :intervalKey
        ORDER BY openTime DESC LIMIT :limit
        """
    )
    suspend fun latest(market: String, symbol: String, intervalKey: String, limit: Int): List<KlineEntity>

    @Query(
        """
        SELECT * FROM kline
        WHERE market = :market AND symbol = :symbol AND intervalKey = :intervalKey AND openTime < :before
        ORDER BY openTime DESC LIMIT :limit
        """
    )
    suspend fun before(
        market: String,
        symbol: String,
        intervalKey: String,
        before: Long,
        limit: Int,
    ): List<KlineEntity>

    @Query("SELECT MIN(openTime) FROM kline WHERE market = :market AND symbol = :symbol AND intervalKey = :intervalKey")
    suspend fun oldestOpenTime(market: String, symbol: String, intervalKey: String): Long?

    /**
     * 列表迷你走势线的数据源：取该币种最近 N 根指定周期的收盘价。
     * 只 SELECT 需要的两列（而非 `*`），1500 根蜡烛也只搬 1500 个 (long, string)。
     */
    @Query(
        """
        SELECT close FROM kline
        WHERE market = :market AND symbol = :symbol AND intervalKey = :intervalKey
          AND openTime >= :fromOpenTime
        ORDER BY openTime ASC LIMIT :limit
        """
    )
    suspend fun recentCloses(
        market: String,
        symbol: String,
        intervalKey: String,
        fromOpenTime: Long,
        limit: Int,
    ): List<String>

    /** 走势线是否有足够数据可画，避免为每个自选都查一次全表。 */
    @Query(
        """
        SELECT COUNT(*) FROM kline
        WHERE market = :market AND symbol = :symbol AND intervalKey = :intervalKey
        """
    )
    suspend fun countFor(market: String, symbol: String, intervalKey: String): Int

    /**
     * 该标的**已缓存过的全部周期**及其根数。
     *
     * 用于走势线降级：用户可能只在 15m/1m 页停留过，缓存里没有首选周期。
     * 与其让列表那一格空着，不如退到「有数据的周期里最粗的一个」再画。
     */
    @Query(
        """
        SELECT intervalKey, COUNT(*) AS n FROM kline
        WHERE market = :market AND symbol = :symbol
        GROUP BY intervalKey
        """
    )
    suspend fun cachedIntervalCounts(market: String, symbol: String): List<IntervalCount>

    /** [cachedIntervalCounts] 的行。 */
    data class IntervalCount(val intervalKey: String, val n: Int)

    @Query("DELETE FROM kline WHERE market = :market AND symbol = :symbol AND intervalKey = :intervalKey")
    suspend fun clearFor(market: String, symbol: String, intervalKey: String)

    /** 切换合约行情接口时整市场清空：不同盘口的蜡烛混进同一 (market, symbol) 会画出假 K 线。 */
    @Query("DELETE FROM kline WHERE market = :market")
    suspend fun clearMarket(market: String)

    /** 只保留每个标的最近 N 根，防止长期累积撑爆存储（PRD 6 存储上限）。 */
    @Query(
        """
        DELETE FROM kline
        WHERE market = :market AND symbol = :symbol AND intervalKey = :intervalKey
          AND openTime < (
            SELECT openTime FROM kline
            WHERE market = :market AND symbol = :symbol AND intervalKey = :intervalKey
            ORDER BY openTime DESC LIMIT 1 OFFSET :keep
          )
        """
    )
    suspend fun trim(market: String, symbol: String, intervalKey: String, keep: Int)
}

@Dao
interface WatchlistDao {

    @Query("SELECT * FROM watchlist WHERE market = :market ORDER BY position ASC")
    fun observeMarket(market: String): Flow<List<WatchlistEntity>>

    @Query("SELECT * FROM watchlist WHERE market = :market ORDER BY position ASC")
    suspend fun findAll(market: String): List<WatchlistEntity>

    @Upsert
    suspend fun upsertAll(items: List<WatchlistEntity>)

    @Query("DELETE FROM watchlist WHERE market = :market AND symbol = :symbol")
    suspend fun remove(market: String, symbol: String)

    @Query("SELECT EXISTS(SELECT 1 FROM watchlist WHERE market = :market AND symbol = :symbol)")
    suspend fun contains(market: String, symbol: String): Boolean
}

@Dao
interface AlertDao {

    @Query("SELECT * FROM alert_rule ORDER BY createdAt DESC")
    fun observeRules(): Flow<List<AlertRuleEntity>>

    @Query("SELECT * FROM alert_rule WHERE id = :id")
    suspend fun findRule(id: Long): AlertRuleEntity?

    @Query("SELECT * FROM alert_rule WHERE enabled = 1")
    suspend fun enabledRules(): List<AlertRuleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRule(rule: AlertRuleEntity): Long

    @Query("UPDATE alert_rule SET enabled = :enabled WHERE id = :id")
    suspend fun setEnabled(id: Long, enabled: Int)

    /**
     * 只改备注，**不动 name**：自动线的名字（`8时EMA50`）是 EMA 压力支撑面板按名字认领
     * 那条线的键（见 `EmaAnalysis.lineOf`），拿备注去写 name 会让面板里那行再也对不上号。
     * 传 null 表示删掉备注（不写空串，读出来两边同义但省一次判空）。
     */
    @Query("UPDATE alert_rule SET note = :note WHERE id = :id")
    suspend fun setNote(id: Long, note: String?)

    /** 只改线型（1 = 虚线），与 [setNote] 同一条理由：不整行 REPLACE。 */
    @Query("UPDATE alert_rule SET dashed = :dashed WHERE id = :id")
    suspend fun setDashed(id: Long, dashed: Int)

    /** 只改右轴价位牌的显隐（1 = 显示），与 [setDashed] 同一条理由。 */
    @Query("UPDATE alert_rule SET showBadge = :show WHERE id = :id")
    suspend fun setShowBadge(id: Long, show: Int)

    @Query("DELETE FROM alert_rule WHERE id = :id")
    suspend fun deleteRule(id: Long)

    @Query("SELECT * FROM alert_state WHERE ruleId = :ruleId")
    suspend fun findState(ruleId: Long): AlertStateEntity?

    @Upsert
    suspend fun upsertState(state: AlertStateEntity)

    /** 规则可能刚被引擎退场/用户删除：同事务确认存在再写，避免给已删规则凭空造孤儿状态行。 */
    @Transaction
    suspend fun upsertStateIfRuleExists(state: AlertStateEntity) {
        if (findRule(state.ruleId) != null) upsertState(state)
    }

    @Query("DELETE FROM alert_state WHERE ruleId = :ruleId")
    suspend fun deleteState(ruleId: Long)

    @Insert
    suspend fun insertLog(log: AlertLogEntity): Long

    @Query("SELECT * FROM alert_log ORDER BY triggeredAt DESC LIMIT :limit")
    fun observeLogs(limit: Int): Flow<List<AlertLogEntity>>

    @Query("SELECT COUNT(*) FROM alert_log WHERE acknowledged = 0")
    fun unreadCount(): Flow<Int>

    @Query("UPDATE alert_log SET acknowledged = 1 WHERE id = :id")
    suspend fun acknowledge(id: Long)

    @Query("UPDATE alert_log SET acknowledged = 1 WHERE acknowledged = 0")
    suspend fun acknowledgeAll()

    // 只删记录，不动 alert_state：规则的「已触发/单次闸门」判定状态与消息列表是两回事，
    // 清空历史不该让单次预警重新响一遍。
    @Query("DELETE FROM alert_log")
    suspend fun deleteAllLogs()

    @Query("UPDATE alert_log SET webhookStatus = :status WHERE id = :id")
    suspend fun setWebhookStatus(id: Long, status: Int)

    @Query("SELECT * FROM alert_log WHERE webhookStatus = :status ORDER BY triggeredAt ASC LIMIT :limit")
    suspend fun logsByWebhookStatus(status: Int, limit: Int): List<AlertLogEntity>

    @Query("DELETE FROM alert_log WHERE triggeredAt < :before")
    suspend fun deleteLogsOlderThan(before: Long)
}

@Dao
interface ChartLineDao {

    @Query("SELECT * FROM chart_line WHERE market = :market AND symbol = :symbol ORDER BY createdAt ASC")
    fun observeLines(market: String, symbol: String): Flow<List<ChartLineEntity>>

    @Upsert
    suspend fun upsert(line: ChartLineEntity): Long

    /**
     * 只改备注，不动几何（价位 / 两个端点）。
     *
     * 不走 [upsert] 是因为那要先把整行读出来再写回去：读与写之间图表可能正拖这根线，
     * 写回去就把刚拖到的位置又盖回旧值。一条 UPDATE 只碰 note 这一列，没有这个窗口。
     */
    @Query("UPDATE chart_line SET note = :note WHERE id = :id")
    suspend fun setNote(id: Long, note: String?)

    /**
     * 单列更新：价签开关 / 挂的告警规则 / 价位。
     *
     * 都不走 [upsert]：读-改-写之间图表可能正拖着这条线，整行写回去会把刚拖到的位置
     * 盖回旧值（与 [setNote] 同一条理由）。自动对齐每轮都要改价位，这是热路径。
     */
    @Query("UPDATE chart_line SET showBadge = :show WHERE id = :id")
    suspend fun setShowBadge(id: Long, show: Int)

    @Query("UPDATE chart_line SET alertRuleId = :ruleId WHERE id = :id")
    suspend fun setAlertRule(id: Long, ruleId: Long?)

    /** 线型（1 = 虚线）。与上面几列同一条理由：只碰这一列，不整行写回。 */
    @Query("UPDATE chart_line SET dashed = :dashed WHERE id = :id")
    suspend fun setDashed(id: Long, dashed: Int)

    /**
     * 规则被删掉时把线上的挂载点清干净（null = 不告警）。
     *
     * 不这么做的话，线会一直指向一个不存在的规则：图上仍是红的（`alertRuleId != null`），
     * 却永远不会响 —— 颜色在撒谎，而用户在面板上看到的还是「已画」。
     */
    @Query("UPDATE chart_line SET alertRuleId = NULL WHERE alertRuleId = :ruleId")
    suspend fun clearAlertRule(ruleId: Long)

    @Query("UPDATE chart_line SET price = :price WHERE id = :id")
    suspend fun setPrice(id: Long, price: String)

    @Query("DELETE FROM chart_line WHERE id = :id")
    suspend fun delete(id: Long)

    /**
     * 清空指定标的的全部画线。
     *
     * 一次语句删完而不是让上层逐条 delete(id)：清空是「一整批消失」的语义，
     * 逐条删在中途失败时会留下半清空的图。
     */
    @Query("DELETE FROM chart_line WHERE market = :market AND symbol = :symbol")
    suspend fun deleteAll(market: String, symbol: String)
}
