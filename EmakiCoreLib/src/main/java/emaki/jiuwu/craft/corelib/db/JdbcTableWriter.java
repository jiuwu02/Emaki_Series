package emaki.jiuwu.craft.corelib.db;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.function.Supplier;

import javax.sql.DataSource;

import emaki.jiuwu.craft.corelib.api.data.TableWriter;

/**
 * Batch write surface for module-owned tables, backed by the shared connection pool.
 *
 * <p>Guards the statement to {@code INSERT}/{@code DELETE} before touching a connection (mirrors
 * {@link JdbcReadonlyQuery}'s read-only guard), binds rows positionally through {@code addBatch},
 * and runs every batch behind {@link SingleWriterGate} so module writes never race the core
 * migration chain or each other.</p>
 */
final class JdbcTableWriter implements TableWriter {

    private final Supplier<? extends DataSource> dataSource;
    private final ExecutorService executor;
    private final SingleWriterGate writeGate;

    JdbcTableWriter(Supplier<? extends DataSource> dataSource, ExecutorService executor,
            SingleWriterGate writeGate) {
        this.dataSource = dataSource;
        this.executor = executor;
        this.writeGate = writeGate;
    }

    @Override
    public CompletableFuture<Integer> executeBatch(String sql, List<Object[]> params) {
        if (params == null) {
            throw new IllegalArgumentException("批量参数不能为 null");
        }
        String statement = sql == null ? "" : sql.trim();
        int cut = statement.indexOf(' ');
        String head = (cut < 0 ? statement : statement.substring(0, cut)).toUpperCase(Locale.ROOT);
        if (!head.equals("INSERT") && !head.equals("DELETE")) {
            throw new IllegalArgumentException("模块表写入仅接受 INSERT/DELETE 语句, 收到: " + head);
        }
        return CompletableFuture.supplyAsync(() -> execute(statement, params), executor);
    }

    private int execute(String statement, List<Object[]> params) {
        try (SingleWriterGate.Scope ignored = writeGate.enter();
                Connection connection = dataSource.get().getConnection()) {
            // 断盘 (SQLITE_BUSY) 中断后, 池连接可能残留半开事务或驱动标志与实际不同步 ——
            // 不复位会导致后续批次恒报 "cannot commit - no transaction is active" 永久卡死。
            recoverTransactionState(connection);
            boolean autoCommit = connection.getAutoCommit();
            connection.setAutoCommit(false);
            try (PreparedStatement prepared = connection.prepareStatement(statement)) {
                for (Object[] row : params) {
                    if (row == null) {
                        throw new IllegalArgumentException("批量参数行不能为 null");
                    }
                    for (int index = 0; index < row.length; index++) {
                        prepared.setObject(index + 1, row[index]);
                    }
                    prepared.addBatch();
                }
                int total = 0;
                for (int count : prepared.executeBatch()) {
                    if (count > 0) {
                        total += count;
                    }
                }
                connection.commit();
                return total;
            } catch (SQLException | RuntimeException exception) {
                try {
                    connection.rollback();
                } catch (SQLException ignoredRollback) {
                    // 回滚失败保留原始异常
                }
                if (exception instanceof RuntimeException runtime) {
                    throw runtime;
                }
                throw new CompletionException(exception);
            } finally {
                try {
                    connection.setAutoCommit(autoCommit);
                } catch (SQLException failedReset) {
                    // 状态复位失败不再抛出: 抛出会覆盖原始异常, 且脏连接回池后
                    // 下一次取用由 recoverTransactionState 自愈
                    try {
                        connection.rollback();
                    } catch (SQLException ignoredRollback2) {
                        // 尽力而为
                    }
                }
            }
        } catch (SQLException exception) {
            throw new CompletionException(exception);
        }
    }

    /** 取用连接前尽力复位残留事务状态, 使断盘中断后的连接可自愈复用。 */
    private static void recoverTransactionState(Connection connection) {
        try {
            if (!connection.getAutoCommit()) {
                try {
                    connection.rollback();
                } catch (SQLException ignoredNoTransaction) {
                    // 标志残留但实际无事务 (或回滚仍被锁挡): 忽略, 交给 setAutoCommit 收敛
                }
                connection.setAutoCommit(true);
            }
        } catch (SQLException ignored) {
            // 复位失败不阻断本批: 后续 setAutoCommit(false) 会重新进入事务模式,
            // 最坏情况本批失败重试, 下一轮再次自愈
        }
    }
}
