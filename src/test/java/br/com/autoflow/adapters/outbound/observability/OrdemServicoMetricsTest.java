package br.com.autoflow.adapters.outbound.observability;

import br.com.autoflow.ports.outbound.OrdemServicoRepositoryPort;
import br.com.autoflow.adapters.outbound.observability.OrdemServicoMetrics.TarefaAgendada;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.mock;

class OrdemServicoMetricsTest {

    @Test
    void registersScheduledTaskFailureCountersAtZeroAndIncrementsTheMatchingTask() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        OrdemServicoMetrics metrics = new OrdemServicoMetrics(
                registry,
                mock(OrdemServicoRepositoryPort.class)
        );
        var cancelamentos = registry.find("autoflow.ordem_servico.processing.failure")
                .tag("processo", TarefaAgendada.CANCELAMENTO_AUTOMATICO.tag())
                .counter();
        var abandonos = registry.find("autoflow.ordem_servico.processing.failure")
                .tag("processo", TarefaAgendada.ABANDONO_TECNICO.tag())
                .counter();

        assertNotNull(cancelamentos);
        assertNotNull(abandonos);
        assertEquals(0.0, cancelamentos.count(), 0.0);
        assertEquals(0.0, abandonos.count(), 0.0);

        metrics.falhaTarefaAgendada(TarefaAgendada.ABANDONO_TECNICO);

        assertEquals(0.0, cancelamentos.count(), 0.0);
        assertEquals(1.0, abandonos.count(), 0.0);
    }

    @Test
    void registersOrderCreatedCounterAtZeroAndIncrementsIt() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        OrdemServicoMetrics metrics = new OrdemServicoMetrics(
                registry,
                mock(OrdemServicoRepositoryPort.class)
        );

        var counter = registry.find("autoflow.ordem_servico.created").counter();

        assertNotNull(counter);
        assertEquals(0.0, counter.count(), 0.0);

        metrics.ordemCriada();

        assertEquals(1.0, counter.count(), 0.0);
    }
}
