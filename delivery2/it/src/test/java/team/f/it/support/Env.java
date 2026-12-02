package team.f.it.support;

import eu.rekawek.toxiproxy.Proxy;
import eu.rekawek.toxiproxy.ToxiproxyClient;
import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.Network;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.lifecycle.Startables;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.toxiproxy.ToxiproxyContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Entorno efímero de Delivery 2 (REQ-05): el equivalente Java del {@code conftest.py} del
 * laboratorio (§3.3). Lo crea el propio test en cada corrida, en una red propia y con puertos
 * aleatorios; nada de esto existe antes de {@code mvn test} ni sobrevive a la JVM (Ryuk + hook).
 *
 * <pre>
 *   test ──HTTP (puerto mapeado)──▶ keycloak ──K1──▶ toxiproxy:8666 ──▶ postgres:5432
 *                                            ├─K3──▶ toxiproxy:8667 ──▶ mailpit:1025
 *                                            └─K4 back-channel ──▶ toxiproxy:8668 ──▶ idp:8080
 *   test ──JDBC (puerto mapeado, SIN Toxiproxy)──▶ postgres     (oráculo: una falla inyectada no lo ciega)
 *   test ──HTTP (puerto mapeado)──▶ mailpit:8025 /api/v1       (oráculo de K3)
 *   test ──HTTP (puerto mapeado)──▶ idp (2.º Keycloak, solo S4/B#; se crea al pedirlo)
 * </pre>
 *
 * Todas las direcciones salen de los contenedores ({@code getHost()}, {@code getMappedPort()}) o
 * de alias internos de la red Docker; ninguna está escrita a mano (PDF §3.4, lab E1.1).
 */
public final class Env implements AutoCloseable {

    public static final String ADMIN = "admin";
    public static final String ADMIN_PW = "admin-test-only";
    /** Puertos INTERNOS de la red Docker (no del host). */
    static final int PG_PORT = 5432, KC_HTTP = 8080, KC_MGMT = 9000, MAILPIT_SMTP = 1025, MAILPIT_API = 8025;
    static final int PROXY_PG = 8666, PROXY_SMTP = 8667, PROXY_IDP = 8668;
    /** Tiempos de espera del arnés (explícitos y registrados en arnes.txt). */
    static final Duration KC_STARTUP = Duration.ofMinutes(5), AUX_STARTUP = Duration.ofSeconds(90);

    private static Env shared;

    private final String label;
    private final boolean directDb;
    private final Network net;
    private final PostgreSQLContainer pg;
    private final ToxiproxyContainer toxi;
    private final GenericContainer<?> mailpit;
    private final GenericContainer<?> kc;
    private GenericContainer<?> idp;
    private ToxiproxyClient toxiClient;
    private Proxy pgProxy, smtpProxy, idpProxy;
    private Db db;

    /** Entorno compartido por las clases de test de una corrida (se crea al primer uso). */
    public static synchronized Env shared() {
        if (shared == null) {
            shared = start("compartido");
            Runtime.getRuntime().addShutdownHook(new Thread(shared::close));
        }
        return shared;
    }

    /**
     * Entorno propio para tests que dejan una parte en mal estado (fallas de K1): no contaminan el
     * entorno compartido. Quien lo pide lo cierra (try-with-resources o {@code @AfterAll}).
     */
    public static Env isolated(String label) {
        return start(label);
    }

    private static Env start(String label) {
        Env e = new Env(label, "E1.7".equals(Results.experiment()));
        e.boot();
        return e;
    }

    private Env(String label, boolean directDb) {
        this.label = label;
        this.directDb = directDb;
        this.net = Network.newNetwork();
        this.pg = new PostgreSQLContainer(DockerImageName.parse(System.getProperty("image.postgres")))
                .withNetwork(net).withNetworkAliases("postgres")
                .withDatabaseName("keycloak").withUsername("kc").withPassword("kc-test-only")
                .withStartupTimeout(AUX_STARTUP);
        this.toxi = new ToxiproxyContainer(DockerImageName.parse(System.getProperty("image.toxiproxy")))
                .withNetwork(net).withNetworkAliases("toxiproxy")
                .withStartupTimeout(AUX_STARTUP);
        this.mailpit = new GenericContainer<>(DockerImageName.parse(System.getProperty("image.mailpit")))
                .withNetwork(net).withNetworkAliases("mailpit")
                // Modo chaos: Mailpit puede RECHAZAR con un código SMTP elegido (falla "la parte rechaza").
                .withEnv("MP_ENABLE_CHAOS", "true")
                .withExposedPorts(MAILPIT_API)
                .waitingFor(Wait.forHttp("/api/v1/info").forPort(MAILPIT_API).withStartupTimeout(AUX_STARTUP));
        String dbHostPort = directDb ? "postgres:" + PG_PORT : "toxiproxy:" + PROXY_PG;
        this.kc = keycloak("keycloak", "start", "keycloak-" + label + ".log")
                .withEnv("KC_DB", "postgres")
                .withEnv("KC_DB_URL", "jdbc:postgresql://" + dbHostPort + "/keycloak")
                .withEnv("KC_DB_USERNAME", "kc")
                .withEnv("KC_DB_PASSWORD", "kc-test-only");
    }

    private GenericContainer<?> keycloak(String alias, String command, String logFile) {
        return new GenericContainer<>(DockerImageName.parse(KeycloakImage.ensureBuilt()))
                .withNetwork(net).withNetworkAliases(alias)
                .withEnv("KC_BOOTSTRAP_ADMIN_USERNAME", ADMIN)
                .withEnv("KC_BOOTSTRAP_ADMIN_PASSWORD", ADMIN_PW)
                .withEnv("KC_HEALTH_ENABLED", "true")
                .withEnv("KC_HTTP_ENABLED", "true")
                // El navegador y el cliente del test entran por host.docker.internal:<puerto aleatorio>.
                .withEnv("KC_HOSTNAME_STRICT", "false")
                // Access log HTTP: evidencia de qué cruzó K2 (lo usa REQ-12).
                .withEnv("KC_HTTP_ACCESS_LOG_ENABLED", "true")
                .withCommand(command)
                .withExposedPorts(KC_HTTP, KC_MGMT)
                .withLogConsumer(f -> Results.appendRaw(logFile, f.getUtf8String()))
                .waitingFor(Wait.forHttp("/health/ready").forPort(KC_MGMT).forStatusCode(200)
                        .withStartupTimeout(KC_STARTUP));
    }

    private void boot() {
        long t0 = System.nanoTime();
        Startables.deepStart(Stream.of(pg, toxi, mailpit)).join();
        long aux = ms(t0);
        try {
            toxiClient = new ToxiproxyClient(toxi.getHost(), toxi.getControlPort());
            pgProxy = toxiClient.createProxy("postgres", "0.0.0.0:" + PROXY_PG, "postgres:" + PG_PORT);
            smtpProxy = toxiClient.createProxy("smtp", "0.0.0.0:" + PROXY_SMTP, "mailpit:" + MAILPIT_SMTP);
            // Back-channel de K4 (token, JWKS). "idp" se resuelve al conectar: el IdP puede arrancar después.
            idpProxy = toxiClient.createProxy("idp", "0.0.0.0:" + PROXY_IDP, "idp:" + KC_HTTP);
        } catch (IOException e) {
            throw new IllegalStateException("No se pudieron crear los proxies de Toxiproxy", e);
        }
        long k0 = System.nanoTime();
        kc.start();
        long kcMs = ms(k0);
        db = Db.forContainer(pg);
        List<String> applied = Experiments.applyAfterMigration(db);
        Results.log("arnes.txt", "entorno '" + label + "' listo: auxiliares(pg,toxiproxy,mailpit)=" + aux
                + " ms, keycloak hasta /health/ready=" + kcMs + " ms (límite " + KC_STARTUP.toSeconds() + " s)"
                + " | K1 vía " + (directDb ? "postgres DIRECTO (E1.7)" : "toxiproxy:" + PROXY_PG)
                + " | keycloak=" + kcUrl() + " mailpit=" + mailpitUrl() + " jdbc=" + db.url() + " toxiproxy_ip=" + toxiproxyIp()
                + (applied.isEmpty() ? "" : " | experimento " + Results.experiment() + ": " + applied));
    }

    /** IdP corporativo sustituto (2.º Keycloak, misma imagen, modo dev con H2 propio). Se crea al pedirlo. */
    public synchronized GenericContainer<?> idp() {
        if (idp == null) {
            idp = keycloak("idp", "start-dev", "idp-" + label + ".log");
            long t0 = System.nanoTime();
            idp.start();
            Results.log("arnes.txt", "IdP del entorno '" + label + "' listo en " + ms(t0) + " ms: " + idpUrl());
        }
        return idp;
    }

    public String kcUrl() {
        return "http://" + kc.getHost() + ":" + kc.getMappedPort(KC_HTTP);
    }

    public String mailpitUrl() {
        return "http://" + mailpit.getHost() + ":" + mailpit.getMappedPort(MAILPIT_API);
    }

    public String idpUrl() {
        GenericContainer<?> c = idp();
        return "http://" + c.getHost() + ":" + c.getMappedPort(KC_HTTP);
    }

    public Db db() {
        return db;
    }

    public Proxy pgProxy() {
        return pgProxy;
    }

    public Proxy smtpProxy() {
        return smtpProxy;
    }

    public Proxy idpProxy() {
        return idpProxy;
    }

    /** Dirección INTERNA del back-channel de K4 (Keycloak → Toxiproxy → IdP). */
    public String idpBackChannel() {
        idp();
        return "http://toxiproxy:" + PROXY_IDP;
    }

    public boolean k1ViaToxiproxy() {
        return !directDb;
    }

    /** Estado "sano" por defecto (como {@code notify.stub()} del lab): sin toxics, proxies habilitados, Mailpit sin chaos. */
    public void resetFaults() {
        try {
            toxiClient.reset();
        } catch (IOException e) {
            throw new IllegalStateException("No se pudo reiniciar Toxiproxy", e);
        }
        mailpit().resetChaos();
    }

    public Mailpit mailpit() {
        return new Mailpit(mailpitUrl());
    }


    /** IP de Toxiproxy dentro de la red del entorno (para comprobar por dónde entra Keycloak a la BD). */
    public String toxiproxyIp() {
        return toxi.getContainerInfo().getNetworkSettings().getNetworks().values().iterator().next().getIpAddress();
    }

    /** Contenedores vivos del entorno (para el test del arnés). */
    public List<GenericContainer<?>> containers() {
        List<GenericContainer<?>> l = new ArrayList<>(List.of(pg, toxi, mailpit, kc));
        if (idp != null) l.add(idp);
        return l;
    }

    @Override
    public void close() {
        if (this != shared) recordCoverage(); // el compartido lo registra CoverageListener, antes del shutdown hook
        for (GenericContainer<?> c : List.of(kc, mailpit, toxi, pg)) {
            try {
                c.stop();
            } catch (RuntimeException ignored) {
                // Ryuk termina de limpiar
            }
        }
        if (idp != null) idp.stop();
        net.close();
    }

    /**
     * Evidencia de cobertura de interacción (REQ-12), tomada antes de destruir el entorno:
     * K1 = filas insertadas/actualizadas/borradas por tabla según PostgreSQL (pg_stat_user_tables);
     * K3 = correos que quedan en el buzón (los anteriores se registran al vaciarlo, Mailpit.deleteAll).
     * PostgreSQL 15+ publica las estadísticas de cada sesión de forma diferida (hasta ~10 s después de
     * quedar inactiva): se esperan 11 s antes de leerlas.
     */
    /** Lo llama {@link CoverageListener} al terminar el plan de pruebas (antes de que la JVM empiece a salir). */
    static synchronized void recordSharedCoverage() {
        if (shared != null) shared.recordCoverage();
    }

    private void recordCoverage() {
        try {
            Thread.sleep(11_000);
            StringBuilder sb = new StringBuilder("# K1 · pg_stat_user_tables del entorno '" + label
                    + "' al cerrarlo (acumulado de toda la corrida, incluida la migración de Liquibase)\ntabla\tinsert\tupdate\tdelete\n");
            for (var r : db.rows("SELECT relname, n_tup_ins, n_tup_upd, n_tup_del FROM pg_stat_user_tables WHERE relname IN "
                    + "('org','org_domain','org_invitation','user_group_membership','keycloak_group','user_entity','federated_identity',"
                    + "'realm','redirect_uris') ORDER BY relname")) {
                sb.append(r.get("relname")).append('\t').append(r.get("n_tup_ins")).append('\t').append(r.get("n_tup_upd"))
                        .append('\t').append(r.get("n_tup_del")).append('\n');
            }
            Results.appendRaw("k1-estadisticas-" + label + ".tsv", sb.toString());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (RuntimeException e) {
            Results.log("arnes.txt", "no se pudieron leer las estadísticas de K1 de '" + label + "': " + e.getMessage());
        }
        try {
            mailpit().snapshot("cierre-" + label);
        } catch (RuntimeException e) {
            Results.log("arnes.txt", "no se pudo registrar el buzón de '" + label + "': " + e.getMessage());
        }
    }

    private static long ms(long t0) {
        return (System.nanoTime() - t0) / 1_000_000;
    }
}
