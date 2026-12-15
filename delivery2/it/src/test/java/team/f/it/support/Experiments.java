package team.f.it.support;

import java.util.List;
import java.util.Map;

/**
 * Experimentos "romper a propósito" (regla 6; lab §4.4). Se activan con {@code -Dexperiment=E#.#}
 * y se aplican sobre la BD <b>efímera</b> de la corrida, después de que Liquibase migró el
 * esquema; no tocan {@code ../keycloak} ni ninguna imagen. Sin la propiedad, el sistema está intacto.
 *
 * <p>Revertir = correr sin {@code -Dexperiment}: la siguiente corrida crea una BD nueva.
 * E0.1 (oráculo con puerto 5432) y E1.7 (K1 sin Toxiproxy) no son DDL: los aplican {@link Db} y {@link Env}.
 */
public final class Experiments {

    /** Experimento → sentencias que se ejecutan tras la migración. */
    static final Map<String, List<String>> DDL = Map.of(
            // Estrechar el límite en un solo lado (lab E1.2): la API sigue aceptando hasta 255.
            "E1.2", List.of("ALTER TABLE org ALTER COLUMN name TYPE varchar(200)"),
            // Quitar la única defensa ante la carrera (lab E1.3).
            "E1.3", List.of("ALTER TABLE org DROP CONSTRAINT uk_org_name"),
            // La BD altera lo que recibe: el valor "usado del otro lado" ya no es el "definido de un lado".
            "E1.4", List.of(
                    "CREATE FUNCTION e14_alter() RETURNS trigger AS $$ BEGIN NEW.name := NEW.name || '~';"
                            + " NEW.alias := NEW.alias || '~'; RETURN NEW; END $$ LANGUAGE plpgsql",
                    "CREATE TRIGGER e14 BEFORE INSERT ON org FOR EACH ROW EXECUTE FUNCTION e14_alter()"),
            // Ensanchar en un lado: la BD acepta un carácter más de lo que dice el contrato.
            "E1.5", List.of(
                    "ALTER TABLE org ALTER COLUMN name TYPE varchar(256)",
                    "ALTER TABLE org ALTER COLUMN alias TYPE varchar(256)",
                    "ALTER TABLE org ALTER COLUMN description TYPE varchar(4001)",
                    "ALTER TABLE org ALTER COLUMN redirect_url TYPE varchar(2049)"),
            // El tipo de membresía cambia al cruzar el conector.
            "E1.6", List.of(
                    "CREATE FUNCTION e16_managed() RETURNS trigger AS $$ BEGIN NEW.membership_type := 'MANAGED';"
                            + " RETURN NEW; END $$ LANGUAGE plpgsql",
                    "CREATE TRIGGER e16 BEFORE INSERT ON user_group_membership FOR EACH ROW EXECUTE FUNCTION e16_managed()"),
            // Falta una tabla de la interfaz de K1.
            "E1.8", List.of("DROP TABLE org_invitation"),
            // El dominio se guarda distinto de como se envió (mayúsculas): ¿sigue funcionando la
            // regla "un dominio, una organización", que solo impone el código?
            "E1.9", List.of(
                    "CREATE FUNCTION e19_upper() RETURNS trigger AS $$ BEGIN NEW.name := upper(NEW.name); RETURN NEW; END $$ LANGUAGE plpgsql",
                    "CREATE TRIGGER e19 BEFORE INSERT ON org_domain FOR EACH ROW EXECUTE FUNCTION e19_upper()"),
            // Codificación con pérdida (como una columna LATIN1/ASCII): en INSERT y en UPDATE, porque
            // E1.4 mostró que Keycloak reescribe nombre y descripción con un UPDATE después del alta.
            "E1.10", List.of(
                    "CREATE FUNCTION e110_lossy() RETURNS trigger AS $$ BEGIN"
                            + " NEW.name := translate(NEW.name, 'áéíóúÁÉÍÓÚñÑü✓—', 'aeiouAEIOUnNu?-');"
                            + " NEW.description := translate(NEW.description, 'áéíóúÁÉÍÓÚñÑü✓—', 'aeiouAEIOUnNu?-');"
                            + " RETURN NEW; END $$ LANGUAGE plpgsql",
                    "CREATE TRIGGER e110 BEFORE INSERT OR UPDATE ON org FOR EACH ROW EXECUTE FUNCTION e110_lossy()"));

    private Experiments() {}

    static List<String> applyAfterMigration(Db db) {
        List<String> stmts = DDL.getOrDefault(Results.experiment(), List.of());
        stmts.forEach(db::exec);
        return stmts;
    }
}
