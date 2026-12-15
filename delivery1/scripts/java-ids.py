"""Mapa método de test Java -> ID(s) de caso, leído de los @DisplayName y de las fuentes @MethodSource.
Uso como módulo: from java_ids import mapa  (o ejecutar para imprimirlo)."""
import re, glob, os
RAIZ = os.path.join(os.path.dirname(__file__), "..", "..", "keycloak", "services", "src", "test", "java", "org", "keycloak", "organization")
ID = r"(?:EP|EX|BV|DT|ST)-\d+\.\d+"

def mapa():
    m = {}
    for f in glob.glob(os.path.join(RAIZ, "**", "*Test.java"), recursive=True):
        src = open(f, encoding="utf-8").read()
        cls = os.path.basename(f)[:-5]
        # @MethodSource("x") + método; los IDs de cada invocación salen de Arguments.of("ID", ...) en x()
        for ms, meth in re.findall(r'@MethodSource\("(\w+)"\)[\s\S]*?void (\w+)\(', src):
            body = re.search(r"static Stream<Arguments> " + ms + r"\(\)\s*\{([\s\S]*?)\n    \}", src).group(1)
            ids = re.findall(r'Arguments\.of\("(' + ID + r')"', body)
            for i, x in enumerate(ids, 1):
                m[(cls, meth, i)] = x
        # El texto del @DisplayName puede contener comillas escapadas (\"), p. ej. BV-3.1.
        for dn, meth in re.findall(r'@DisplayName\("(' + ID + r')(?:[^"\\]|\\.)*"\)\s*void (\w+)\(', src):
            m[(cls, meth, None)] = dn
    return m

if __name__ == "__main__":
    for k, v in sorted(mapa().items(), key=lambda kv: kv[1]):
        print(v, k)
