package br.com.autoflow.adapters.outbound.observability;

import br.com.autoflow.domain.enums.StatusOS;
import br.com.autoflow.domain.model.OrdemServico;
import br.com.autoflow.ports.outbound.OrdemServicoRepositoryPort;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

@Component
public class OrdemServicoMetrics {

    private final MeterRegistry registry;

    public OrdemServicoMetrics(MeterRegistry registry, OrdemServicoRepositoryPort repository) {
        this.registry = registry;

        registry.gauge(
                "autoflow.ordem_servico.active",
                repository,
                value -> value.countByStatusOSNotIn(
                        List.of(StatusOS.ENTREGUE, StatusOS.CANCELADA, StatusOS.ABANDONADO)
                ).doubleValue()
        );
    }

    public void ordemCriada() {
        counter("autoflow.ordem_servico.created").increment();
    }

    public void ordemCancelada(String motivo) {
        Counter.builder("autoflow.ordem_servico.cancelled")
                .description("Ordens de serviço canceladas")
                .tag("motivo", motivo)
                .register(registry)
                .increment();
    }

    public void statusAlterado(StatusOS statusAnterior, StatusOS statusNovo) {
        Counter.builder("autoflow.ordem_servico.status.changed")
                .description("Mudanças de status das ordens de serviço")
                .tag("status_anterior", statusAnterior.name())
                .tag("status_novo", statusNovo.name())
                .register(registry)
                .increment();
    }

    public void tempoNoStatus(StatusOS status, long durationSeconds) {
        if (durationSeconds < 0) {
            return;
        }

        Timer.builder("autoflow.ordem_servico.status.duration")
                .description("Tempo gasto em um status da ordem de serviço")
                .tag("status", status.name())
                .publishPercentiles(0.5, 0.95, 0.99)
                .register(registry)
                .record(Duration.ofSeconds(durationSeconds));
    }

    public void tempoIntegracao(String integracao, String resultado, Duration duration) {
        Timer.builder("autoflow.integration.duration")
                .description("Duração de integrações externas")
                .tag("integracao", integracao)
                .tag("resultado", resultado)
                .register(registry)
                .record(duration);
    }

    public void registrarDuracaoConhecida(StatusOS statusAnterior, OrdemServico ordemServico) {
        LocalDateTime inicio = null;
        LocalDateTime fim = null;

        switch (statusAnterior) {
            case RECEBIDA -> {
                inicio = ordemServico.getDtAberturaOs();
                fim = ordemServico.getDtInicioDiagnostico();
            }
            case EM_DIAGNOSTICO -> {
                inicio = ordemServico.getDtInicioDiagnostico();
                fim = ordemServico.getDtFimDiagnostico();
            }
            case ORCAMENTO_APROVADO -> {
                inicio = ordemServico.getDtAprovacaoOrcamento();
                fim = ordemServico.getDataInicioExecucao();
            }
            case EM_EXECUCAO -> {
                inicio = ordemServico.getDataInicioExecucao();
                fim = ordemServico.getDataFimExecucao();
            }
            case FINALIZADA -> {
                inicio = ordemServico.getDataFimExecucao();
                fim = ordemServico.getDtEncerramentoOs();
            }
            default -> { }
        }

        if (inicio != null && fim != null) {
            long segundos = Duration.between(
                    inicio.atZone(ZoneId.systemDefault()),
                    fim.atZone(ZoneId.systemDefault())
            ).getSeconds();
            tempoNoStatus(statusAnterior, segundos);
        }
    }

    private Counter counter(String name) {
        return registry.counter(name);
    }
}
