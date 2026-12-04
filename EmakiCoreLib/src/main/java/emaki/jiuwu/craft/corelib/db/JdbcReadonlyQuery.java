package emaki.jiuwu.craft.corelib.db;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;

import javax.sql.DataSource;

import emaki.jiuwu.craft.corelib.api.data.ReadonlyQuery;

/**
 * Read-only query surface backed by the shared connection pool.
 *
 * <p>Guards the statement to {@code SELECT}/{@code SHOW} before touching a connection, binds all
 * parameters positionally, and returns rows as maps without ever exposing the connection.</p>
 */
final class JdbcReadonlyQuery implements ReadonlyQuery {

    private final Supplier<? extends DataSource> dataSource;

    JdbcReadonlyQuery(Supplier<? extends DataSource> dataSource) {
        this.dataSource = dataSource;
    }

    @Override
    public List<Map<String, Object>> query(String sql, Object... params) {
        String statement = sql == null ? "" : sql.trim();
        int cut = statement.indexOf(' ');
        String head = (cut < 0 ? statement : statement.substring(0, cut)).toUpperCase(Locale.ROOT);
        if (!head.equals("SELECT") && !head.equals("SHOW")) {
            throw new IllegalArgumentException("只读查询仅接受 SELECT/SHOW 语句, 收到: " + head);
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        try (Connection connection = dataSource.get().getConnection();
                PreparedStatement prepared = connection.prepareStatement(statement)) {
            if (params != null) {
                for (int index = 0; index < params.length; index++) {
                    prepared.setObject(index + 1, params[index]);
                }
            }
            try (ResultSet resultSet = prepared.executeQuery()) {
                ResultSetMetaData meta = resultSet.getMetaData();
                int columnCount = meta.getColumnCount();
                while (resultSet.next()) {
                    Map<String, Object> row = new LinkedHashMap<>();
                    for (int column = 1; column <= columnCount; column++) {
                        row.put(meta.getColumnLabel(column), resultSet.getObject(column));
                    }
                    rows.add(row);
                }
            }
        } catch (SQLException exception) {
            throw new IllegalStateException("只读查询执行失败: " + exception.getMessage(), exception);
        }
        return rows;
    }
}
