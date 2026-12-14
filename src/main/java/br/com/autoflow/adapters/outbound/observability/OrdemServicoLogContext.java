package br.com.autoflow.adapters.outbound.observability;

import br.com.autoflow.domain.enums.StatusOS;
import org.slf4j.MDC;

import java.util.UUID;

public final class OrdemServicoLogContext implements AutoCloseable {

    private static final String ORDEM_SERVICO_ID = "ordem_servico_id";
    private static final String STATUS_ANTERIOR = "status_anterior";
    private static final String STATUS_NOVO = "status_novo";
    private static final String MOTIVO = "motivo";

    private OrdemServicoLogContext(UUID ordemServicoId,
                                   StatusOS statusAnterior,
                                   StatusOS statusNovo,
                                   String motivo) {
        MDC.put(ORDEM_SERVICO_ID, ordemServicoId.toString());
        MDC.put(STATUS_ANTERIOR, statusAnterior.name());
        MDC.put(STATUS_NOVO, statusNovo.name());
        MDC.put(MOTIVO, motivo);
    }

    public static OrdemServicoLogContext forStatusChange(UUID ordemServicoId,
                                                         StatusOS statusAnterior,
                                                         StatusOS statusNovo,
                                                         String motivo) {
        return new OrdemServicoLogContext(ordemServicoId, statusAnterior, statusNovo, motivo);
    }

    @Override
    public void close() {
        MDC.remove(ORDEM_SERVICO_ID);
        MDC.remove(STATUS_ANTERIOR);
        MDC.remove(STATUS_NOVO);
        MDC.remove(MOTIVO);
    }
}
