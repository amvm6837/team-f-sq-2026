-- Infraestructura de aserción del tier de datos (REQ-02). Equivalente PL/pgSQL de assert_equals /
-- try_insert del Laboratorio 1, con un oráculo más fuerte: un rechazo se verifica por su SQLSTATE
-- y, cuando importa, por el NOMBRE de la restricción que lo produjo (lección E2.3: un rechazo por
-- otro motivo es FAIL).
--
-- Lo incluye cada suite con \ir. No se ejecuta solo (el runner omite los archivos "_*.sql").
-- Todo es temporal (pg_temp): nada queda en la BD al cerrar la sesión.
--
-- Contadores: secuencias temporales. nextval() NO es transaccional, así que el conteo sobrevive a los
-- ROLLBACK TO SAVEPOINT con que se aísla cada caso.

\set ON_ERROR_STOP 1
\set QUIET 1
\pset tuples_only on
\pset format unaligned
SET client_min_messages = warning;

CREATE TEMP SEQUENCE sq_pass;
CREATE TEMP SEQUENCE sq_fail;

-- Registra el veredicto de un caso y devuelve la línea a imprimir.
CREATE FUNCTION pg_temp.sq_report(p_id text, p_desc text, p_ok boolean, p_detail text)
RETURNS text LANGUAGE plpgsql AS $$
BEGIN
  IF p_ok THEN
    PERFORM nextval('sq_pass');
    RETURN format('PASS %s %s [%s]', p_id, p_desc, p_detail);
  END IF;
  PERFORM nextval('sq_fail');
  RETURN format('FAIL %s %s: %s', p_id, p_desc, p_detail);
END $$;

-- Caso de prueba: ejecuta el estímulo (p_sql) y compara con el resultado esperado.
--   p_state       SQLSTATE esperado: '00000' = aceptado; '23502' not_null; '23505' unique;
--                 '23503' foreign_key; '22001' string_data_right_truncation.
--   p_constraint  (opcional) nombre de la restricción que debe producir el rechazo.
--   p_check_sql   (opcional) consulta que devuelve un valor (text) y que se evalúa DESPUÉS del
--                 estímulo, si fue aceptado; p_check_expected es su valor esperado.
-- Si el estímulo falla, sus efectos se deshacen (subtransacción implícita del bloque EXCEPTION).
CREATE FUNCTION pg_temp.sq_case(p_id text, p_desc text, p_sql text, p_state text,
                                p_constraint text DEFAULT NULL,
                                p_check_sql text DEFAULT NULL, p_check_expected text DEFAULT NULL)
RETURNS text LANGUAGE plpgsql AS $$
DECLARE
  got_state text := '00000';
  got_con   text;
  got_msg   text;
  got_check text;
  ok        boolean;
  detail    text;
BEGIN
  BEGIN
    EXECUTE p_sql;
  EXCEPTION WHEN OTHERS THEN
    GET STACKED DIAGNOSTICS got_state = RETURNED_SQLSTATE, got_con = CONSTRAINT_NAME, got_msg = MESSAGE_TEXT;
  END;

  ok := got_state = p_state AND (p_constraint IS NULL OR got_con IS NOT DISTINCT FROM p_constraint);
  detail := format('esperado %s%s, obtenido %s%s', p_state, coalesce(' ' || p_constraint, ''),
                   got_state, coalesce(' ' || nullif(got_con, ''), ''));

  IF ok AND p_check_sql IS NOT NULL THEN
    EXECUTE p_check_sql INTO got_check;
    ok := got_check IS NOT DISTINCT FROM p_check_expected;
    detail := detail || format('; verificación: esperado %s, obtenido %s',
                               coalesce(p_check_expected, 'NULL'), coalesce(got_check, 'NULL'));
  END IF;

  IF NOT ok AND got_msg IS NOT NULL THEN
    detail := detail || ' — ' || got_msg;
  END IF;
  RETURN pg_temp.sq_report(p_id, p_desc, ok, detail);
END $$;

-- Fixture: organización válida (todas las NOT NULL con valores válidos).
CREATE FUNCTION pg_temp.sq_new_org(p_id text, p_realm text, p_group text, p_name text, p_alias text)
RETURNS void LANGUAGE sql AS $$
  INSERT INTO org (id, enabled, realm_id, group_id, name, alias)
  VALUES (p_id, true, p_realm, p_group, p_name, p_alias);
$$;

-- Fixture: proveedor de identidad mínimo (internal_id es la PK referenciada por ORG_DOMAIN.IDP_ID;
-- REALM_ID es nullable, así que no hace falta crear un realm).
CREATE FUNCTION pg_temp.sq_new_idp(p_id text, p_alias text)
RETURNS void LANGUAGE sql AS $$
  INSERT INTO identity_provider (internal_id, enabled, provider_alias, provider_id)
  VALUES (p_id, true, p_alias, 'oidc');
$$;

-- Aislamiento: ninguna fila de prueba (prefijo 'sqt-') debe existir antes ni después de la suite.
CREATE FUNCTION pg_temp.sq_leftovers() RETURNS bigint LANGUAGE sql AS $$
  SELECT (SELECT count(*) FROM org WHERE id LIKE 'sqt-%')
       + (SELECT count(*) FROM org_domain WHERE id LIKE 'sqt-%')
       + (SELECT count(*) FROM identity_provider WHERE internal_id LIKE 'sqt-%');
$$;

-- Resumen de la suite. Con al menos un FAIL lanza un error: psql (ON_ERROR_STOP) sale con código != 0.
CREATE FUNCTION pg_temp.sq_summary(p_suite text) RETURNS text LANGUAGE plpgsql AS $$
DECLARE p bigint; f bigint;
BEGIN
  SELECT CASE WHEN is_called THEN last_value ELSE 0 END INTO p FROM sq_pass;
  SELECT CASE WHEN is_called THEN last_value ELSE 0 END INTO f FROM sq_fail;
  IF f > 0 THEN
    RAISE EXCEPTION 'RESUMEN %: % PASS, % FAIL', p_suite, p, f;
  END IF;
  RETURN format('RESUMEN %s: %s PASS, %s FAIL', p_suite, p, f);
END $$;

SELECT CASE WHEN pg_temp.sq_leftovers() = 0 THEN 'precondición: sin filas de prueba previas'
            ELSE 'precondición FALLIDA: hay filas sqt-% previas' END;
DO $$ BEGIN
  IF pg_temp.sq_leftovers() <> 0 THEN RAISE EXCEPTION 'La BD tiene filas de prueba (sqt-%%) de una corrida anterior'; END IF;
END $$;
