package team.f.it.support;

import org.junit.platform.launcher.TestExecutionListener;
import org.junit.platform.launcher.TestPlan;

/**
 * Registra la evidencia de cobertura de interacción del entorno compartido (REQ-12) cuando termina el
 * plan de pruebas, dentro de la ejecución normal: el shutdown hook que cierra el entorno corre con el
 * tiempo límite de salida de Surefire y no debe esperar a las estadísticas de PostgreSQL.
 * Registrado en META-INF/services/org.junit.platform.launcher.TestExecutionListener.
 */
public class CoverageListener implements TestExecutionListener {
    @Override
    public void testPlanExecutionFinished(TestPlan testPlan) {
        Env.recordSharedCoverage();
    }
}
