package team.f.it.support;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Oráculo al otro lado de K1: una conexión JDBC <b>propia del test</b>, independiente de Keycloak
 * (lab §3.3, fixture {@code db}). Va directo al puerto mapeado de PostgreSQL, no a través de
 * Toxiproxy, para que una falla inyectada en K1 no ciegue al oráculo.
 *
 * <p>Cada consulta abre y cierra su conexión con autocommit: ve exactamente lo que Keycloak ya
 * confirmó. {@code ROLLBACK} no sirve para aislar (Keycloak y el oráculo usan conexiones
 * distintas); el aislamiento es por realm (ver {@link KcAdmin#createRealm}).
 */
public final class Db {

    private final String url, user, password;

    private Db(String url, String user, String password) {
        this.url = url;
        this.user = user;
        this.password = password;
    }

    static Db forContainer(PostgreSQLContainer pg) {
        String host = pg.getHost();
        int port = pg.getMappedPort(Env.PG_PORT);
        if ("E0.1".equals(Results.experiment())) {
            // E0.1 (= E1.1 del lab): dirección escrita a mano en lugar del puerto mapeado.
            port = 5432;
        }
        return new Db("jdbc:postgresql://" + host + ":" + port + "/" + pg.getDatabaseName(), pg.getUsername(), pg.getPassword());
    }

    public String url() {
        return url;
    }

    public long count(String sql, Object... params) {
        Object v = scalar(sql, params);
        return v == null ? 0 : ((Number) v).longValue();
    }

    public Object scalar(String sql, Object... params) {
        List<Map<String, Object>> r = rows(sql, params);
        return r.isEmpty() ? null : r.get(0).values().iterator().next();
    }

    public String str(String sql, Object... params) {
        Object v = scalar(sql, params);
        return v == null ? null : v.toString();
    }

    public List<Map<String, Object>> rows(String sql, Object... params) {
        try (Connection c = connect(); PreparedStatement ps = c.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) ps.setObject(i + 1, params[i]);
            try (ResultSet rs = ps.executeQuery()) {
                ResultSetMetaData md = rs.getMetaData();
                List<Map<String, Object>> out = new ArrayList<>();
                while (rs.next()) {
                    Map<String, Object> row = new LinkedHashMap<>();
                    for (int i = 1; i <= md.getColumnCount(); i++) row.put(md.getColumnLabel(i).toLowerCase(), rs.getObject(i));
                    out.add(row);
                }
                return out;
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Oráculo JDBC (" + url + "): " + e.getMessage() + " | SQL: " + sql, e);
        }
    }

    /** Solo para experimentos E#.# y preparación explícita; los casos no escriben en la BD. */
    public void exec(String sql) {
        try (Connection c = connect(); Statement s = c.createStatement()) {
            s.execute(sql);
        } catch (SQLException e) {
            throw new IllegalStateException("JDBC exec: " + e.getMessage() + " | SQL: " + sql, e);
        }
    }

    private Connection connect() throws SQLException {
        DriverManager.setLoginTimeout(10);
        return DriverManager.getConnection(url, user, password);
    }
}
