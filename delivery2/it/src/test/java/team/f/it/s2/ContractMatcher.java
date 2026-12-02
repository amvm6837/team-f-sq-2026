package team.f.it.s2;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Comparación del contrato K2 (lab §6, "matching by type + rules"), escrita a mano porque Pact no
 * está en el repo. Devuelve la lista de discrepancias, cada una con su ruta JSON:
 * <ul>
 *   <li><b>Por tipo</b>: cada campo del ejemplo debe existir en lo observado con el mismo tipo JSON
 *       (el proveedor puede enviar más campos, nunca menos ni de otro tipo). Un array de ejemplo
 *       no vacío usa su primer elemento como plantilla de cada elemento observado.</li>
 *   <li><b>Reglas</b>: ruta JSON ({@code $}, {@code .campo}, {@code [n]}) → regex sobre el valor
 *       como texto, o {@code len=N} para la longitud de un array.</li>
 * </ul>
 */
final class ContractMatcher {

    private static final Pattern STEP = Pattern.compile("\\.([A-Za-z_][A-Za-z0-9_]*)|\\[(\\d+)]");

    private ContractMatcher() {}

    static List<String> byType(JsonNode expected, JsonNode actual, String path) {
        List<String> out = new ArrayList<>();
        compare(expected, actual, path, out);
        return out;
    }

    private static void compare(JsonNode exp, JsonNode act, String path, List<String> out) {
        if (act == null || act.isMissingNode()) {
            out.add(path + ": falta (se esperaba " + type(exp) + ")");
            return;
        }
        if (!type(exp).equals(type(act))) {
            out.add(path + ": tipo " + type(act) + ", se esperaba " + type(exp));
            return;
        }
        if (exp.isObject()) {
            for (Iterator<Map.Entry<String, JsonNode>> it = exp.fields(); it.hasNext(); ) {
                Map.Entry<String, JsonNode> f = it.next();
                compare(f.getValue(), act.get(f.getKey()), path + "." + f.getKey(), out);
            }
        } else if (exp.isArray() && !exp.isEmpty()) {
            for (int i = 0; i < act.size(); i++) compare(exp.get(0), act.get(i), path + "[" + i + "]", out);
        }
    }

    static List<String> rules(JsonNode rules, JsonNode actual) {
        List<String> out = new ArrayList<>();
        if (rules == null) return out;
        rules.fields().forEachRemaining(r -> {
            JsonNode v = at(actual, r.getKey());
            String rule = r.getValue().asText();
            if (v == null || v.isMissingNode()) {
                out.add(r.getKey() + ": falta (regla " + rule + ")");
            } else if (rule.startsWith("len=")) {
                int n = Integer.parseInt(rule.substring(4));
                if (!v.isArray() || v.size() != n) out.add(r.getKey() + ": longitud " + (v.isArray() ? v.size() : "no-array") + ", regla " + rule);
            } else if (!Pattern.compile(rule).matcher(v.isValueNode() ? v.asText() : v.toString()).find()) {
                out.add(r.getKey() + ": \"" + (v.isValueNode() ? v.asText() : v) + "\" no cumple " + rule);
            }
        });
        return out;
    }

    static JsonNode at(JsonNode root, String path) {
        if (!path.startsWith("$")) throw new IllegalArgumentException(path);
        JsonNode n = root;
        Matcher m = STEP.matcher(path.substring(1));
        while (n != null && m.find()) {
            n = m.group(1) != null ? n.get(m.group(1)) : n.get(Integer.parseInt(m.group(2)));
        }
        return n;
    }

    static String type(JsonNode n) {
        if (n.isObject()) return "object";
        if (n.isArray()) return "array";
        if (n.isTextual()) return "string";
        if (n.isNumber()) return "number";
        if (n.isBoolean()) return "boolean";
        return "null";
    }
}
