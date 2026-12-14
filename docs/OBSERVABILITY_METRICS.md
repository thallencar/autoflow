# Métricas e monitoramento

## Objetivo

Esta documentação descreve as métricas implementadas no AutoFlow. As métricas permitem acompanhar disponibilidade, latência, erros, operação das Ordens de Serviço e uso dos recursos do Kubernetes.

## Micrometer

O projeto utiliza Micrometer por meio do Spring Boot Actuator e do registro Prometheus.

Dependência adicionada:

```xml
<dependency>
    <groupId>io.micrometer</groupId>
    <artifactId>micrometer-registry-prometheus</artifactId>
</dependency>
```

Micrometer é uma camada de instrumentação. Ela cria e registra métricas independentemente da plataforma usada posteriormente para armazenamento e visualização.

O endpoint de métricas é:

```text
GET /actuator/prometheus
```

Ele foi habilitado em `application.properties` junto com os endpoints de health e info.

## Métricas HTTP

O Micrometer combinado ao Spring Boot coleta métricas HTTP de servidor automaticamente.

Exemplo de métrica gerada:

```text
http_server_requests_seconds_count
http_server_requests_seconds_sum
http_server_requests_seconds_max
```

Essas métricas podem ser filtradas por:

- método HTTP;
- URI;
- status HTTP;
- resultado da execução;
- exception.

Elas permitem acompanhar:

- quantidade de chamadas por endpoint;
- latência das requisições;
- quantidade de respostas `4xx`;
- quantidade de respostas `5xx`;
- percentis de duração.

Os histogramas percentuais HTTP foram habilitados com:

```properties
management.metrics.distribution.percentiles-histogram.http.server.requests=true
```

Isso permite consultar percentis como `p50`, `p95` e `p99` na plataforma de métricas compatível.

## Métricas de Ordens de Serviço

A classe `OrdemServicoMetrics` centraliza as métricas de negócio.

### Ordens criadas

```text
autoflow_ordem_servico_created_total
```

Incrementada após cada criação persistida com sucesso.

Objetivo:

- acompanhar o volume diário de novas Ordens de Serviço;
- comparar períodos;
- criar alertas em caso de queda ou crescimento anormal.

### Ordens canceladas

```text
autoflow_ordem_servico_cancelled_total
```

Tags:

- `motivo`.

Motivos atuais:

- `solicitada_na_api`;
- `automatico_por_falta_de_aprovacao`.

Isso permite distinguir cancelamentos solicitados de cancelamentos automáticos.

### Mudanças de status

```text
autoflow_ordem_servico_status_changed_total
```

Tags:

- `status_anterior`;
- `status_novo`.

Exemplo:

```text
autoflow_ordem_servico_status_changed_total{status_anterior="RECEBIDA",status_novo="EM_DIAGNOSTICO"}
```

Essa métrica permite medir o volume e o fluxo das transições da Ordem de Serviço.

### Tempo gasto em um status

```text
autoflow_ordem_servico_status_duration_seconds
```

Tag:

- `status`.

Percentis publicados:

- p50;
- p95;
- p99.

A aplicação registra durações quando o domínio possui timestamps compatíveis:

- `RECEBIDA`: abertura até início do diagnóstico;
- `EM_DIAGNOSTICO`: início até fim do diagnóstico;
- `ORCAMENTO_APROVADO`: aprovação até início da execução;
- `EM_EXECUCAO`: início até fim da execução;
- `FINALIZADA`: fim da execução até encerramento.

O status `AGUARDANDO_APROVACAO` não possui uma data de entrada persistida no modelo atual. Por isso, seu tempo não pode ser calculado corretamente sem armazenar esse timestamp no banco. Essa limitação deve ser resolvida adicionando uma data de entrada nesse status ou um histórico persistido de todas as transições.

A medição atual registra apenas pares de timestamps confiáveis. Ela não estimula dados incorretos a partir de campos sem relação direta.

### Ordens ativas

```text
autoflow_ordem_servico_active
```

Gauge calculado dinamicamente, excluindo Ordens com status:

- `ENTREGUE`;
- `CANCELADA`;
- `ABANDONADO`.

Um gauge representa o valor atual. Diferentemente de um counter, ele pode aumentar ou diminuir.

## Métricas de integrações externas

Foi criado o timer:

```text
autoflow_integration_duration_seconds
```

Tags previstas:

- `integracao`;
- `resultado`.

Exemplo de uso futuro:

```java
ordemServicoMetrics.tempoIntegracao(
    "provedor_pagamento",
    "sucesso",
    duracao
);
```

O código atual não contém integrações HTTP externas identificáveis, como REST, gRPC, fila ou serviço externo. Portanto, nenhuma integração real está sendo instrumentada ainda.

Criar o timer antes de uma integração existente não gera dados úteis sem chamadas adicionais ao redor da integração.

## Métricas de CPU e memória

CPU e memória não devem ser medidas pelo código Java isoladamente. O Kubernetes já fornece:

- uso de CPU dos containers;
- uso de memória dos containers;
- limites e requests configurados;
- número de réplicas;
- restarts;
- estado dos pods.

O cluster coleta esses dados por meio de métricas do Kubernetes. O Datadog ou New Relic pode coletar e correlacionar esses dados com logs e traces da aplicação.

Os recursos estão definidos em:

```text
k8s/deployment.yaml
```

## Dashboards recomendados

### Infraestrutura

- CPU por pod;
- memória por pod;
- número de réplicas;
- restarts;
- latência HTTP;
- erros HTTP `5xx`;
- readiness e liveness.

### Negócio

- Ordens criadas por dia;
- Ordens canceladas por motivo;
- Ordens ativas;
- volume por status;
- transições entre status;
- tempo de diagnóstico;
- tempo de execução;
- tempo até encerramento.

## Boas práticas

- Métricas não devem conter CPF, email, token ou ID individual em alta cardinalidade.
- IDs individuais devem ser usados em logs e traces, não como tag de métricas.
- Status e motivos são categorias controladas e adequados como tags.
- Counters representam eventos acumulados.
- Gauges representam valores atuais.
- Timers representam duração e percentis.
- Métricas de infraestrutura devem ser correlacionadas com métricas de aplicação.
- Percentis devem ser usados com cautela em ambientes distribuídos.
