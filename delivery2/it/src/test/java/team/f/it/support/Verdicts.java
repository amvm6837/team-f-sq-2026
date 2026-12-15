package team.f.it.support;

import java.util.Optional;
import org.junit.jupiter.api.extension.AfterTestExecutionCallback;
import org.junit.jupiter.api.extension.BeforeTestExecutionCallback;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.extension.TestWatcher;

/**
 * Veredicto por test (PDF §3.4 "report a verdict for each test"): escribe en
 * {@code results/<suite>/<run>/veredictos.txt} una línea {@code PASS|FAIL|ERROR|SKIP <ID y nombre> <ms>}.
 * FAIL = una aserción del contrato no se cumplió; ERROR = el test no pudo llegar a la aserción
 * (fixture, conexión…). Se distinguen porque significan cosas distintas en los hallazgos.
 */
public class Verdicts implements TestWatcher, BeforeTestExecutionCallback, AfterTestExecutionCallback {

    private static final ExtensionContext.Namespace NS = ExtensionContext.Namespace.create(Verdicts.class);

    @Override
    public void beforeTestExecution(ExtensionContext ctx) {
        ctx.getStore(NS).put("t0", System.nanoTime());
    }

    @Override
    public void afterTestExecution(ExtensionContext ctx) {
        Long t0 = ctx.getStore(NS).get("t0", Long.class);
        ctx.getStore(NS).put("ms", t0 == null ? -1L : (System.nanoTime() - t0) / 1_000_000);
    }

    @Override
    public void testSuccessful(ExtensionContext ctx) {
        write(ctx, "PASS", null);
    }

    @Override
    public void testFailed(ExtensionContext ctx, Throwable cause) {
        write(ctx, cause instanceof AssertionError ? "FAIL" : "ERROR", cause);
    }

    @Override
    public void testAborted(ExtensionContext ctx, Throwable cause) {
        write(ctx, "SKIP", cause);
    }

    @Override
    public void testDisabled(ExtensionContext ctx, Optional<String> reason) {
        write(ctx, "SKIP", null);
    }

    private static void write(ExtensionContext ctx, String verdict, Throwable cause) {
        Long ms = ctx.getStore(NS).get("ms", Long.class);
        String why = cause == null ? "" : "  ← " + firstLine(cause);
        Results.log("veredictos.txt", String.format("%-5s %s  (%d ms)%s", verdict, name(ctx), ms == null ? -1 : ms, why));
    }

    private static String name(ExtensionContext ctx) {
        String parent = ctx.getParent().filter(p -> p.getTestMethod().isPresent()).map(ExtensionContext::getDisplayName).orElse(null);
        return parent == null ? ctx.getDisplayName() : parent + " " + ctx.getDisplayName();
    }

    private static String firstLine(Throwable t) {
        String m = String.valueOf(t.getMessage());
        int nl = m.indexOf('\n');
        return t.getClass().getSimpleName() + ": " + (nl < 0 ? m : m.substring(0, nl));
    }
}
