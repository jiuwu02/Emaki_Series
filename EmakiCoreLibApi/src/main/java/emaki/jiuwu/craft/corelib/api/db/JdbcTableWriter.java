package emaki.jiuwu.craft.corelib.api.db;
import emaki.jiuwu.craft.corelib.api.db.SingleWriterGate;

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

@Deprecated(forRemoval = false)
public final class JdbcTableWriter implements TableWriter {

    private final Supplier<? extends DataSource> dataSource;
    private final ExecutorService executor;
    private final SingleWriterGate writeGate;

    public JdbcTableWriter(Supplier<? extends DataSource> dataSource, ExecutorService executor,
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
                }
                if (exception instanceof RuntimeException runtime) {
                    throw runtime;
                }
                throw new CompletionException(exception);
            } finally {
                try {
                    connection.setAutoCommit(autoCommit);
                } catch (SQLException failedReset) {
                    try {
                        connection.rollback();
                    } catch (SQLException ignoredRollback2) {
                    }
                }
            }
        } catch (SQLException exception) {
            throw new CompletionException(exception);
        }
    }

    private static void recoverTransactionState(Connection connection) {
        try {
            if (!connection.getAutoCommit()) {
                try {
                    connection.rollback();
                } catch (SQLException ignoredNoTransaction) {
                }
                connection.setAutoCommit(true);
            }
        } catch (SQLException ignored) {
        }
    }
}
