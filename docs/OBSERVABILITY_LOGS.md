# Logs estruturados e correlação de requisições

## Objetivo

Esta documentação explica a implementação de logs estruturados no AutoFlow. O objetivo é produzir registros fáceis de ler por pessoas e seguros de interpretar por ferramentas de monitoramento, como Datadog, New Relic, Elasticsearch ou Amazon CloudWatch.

## O que são logs estruturados

Um log tradicional pode ser enviado como texto livre:

```text
A OS 123 foi cancelada automaticamente
```

O texto é compreensível, mas dificulta buscas, agregações e alertas precisos. Uma plataforma de observabilidade precisa interpretar a frase, o que pode causar inconsistências quando a linguagem muda.

Os logs do projeto são produzidos em JSON. Os dados importantes ficam separados em campos:

```json
{
  "message": "ordem_servico_status_alterada",
  "ordem_servico_id": "123",
  "status_anterior": "AGUARDANDO_APROVACAO",
  "status_novo": "CANCELADA",
  "motivo": "cancelamento_automatico_por_falta_de_aprovacao"
}
```

Com essa representação, é possível pesquisar diretamente por:

- ID da Ordem de Serviço;
- status anterior;
- novo status;
- motivo da alteração;
- Request ID;
- Trace ID;
- endpoint;
- método HTTP;
- status HTTP;
- duração da requisição;
- nível do log;
- data e hora.

## Tecnologias utilizadas

### Logback

O Spring Boot utiliza o Logback para gerar os logs da aplicação.

A configuração está em:

```text
src/main/resources/logback-spring.xml
```

Ela direciona os eventos de log para a saída padrão do contêiner em formato JSON.

### Logstash Logback Encoder

A dependência `net.logstash.logback:logstash-logback-encoder` transforma um evento de log em JSON.

Campos comuns incluem:

- `timestamp`: momento em que o log foi produzido;
- `level`: nível do log, como `INFO`, `WARN` ou `ERROR`;
- `logger_name`: classe que escreveu o log;
- `thread_name`: thread responsável pelo processamento;
- `message`: nome estável do evento;
- `stack_trace`: pilha de erro, quando uma exceção é registrada;
- campos adicionados pelo MDC.

## MDC

MDC significa **Mapped Diagnostic Context**.

Ele representa um conjunto temporário de campos associado à execução atual da thread. O MDC permite que um campo seja definido separadamente do texto da mensagem:

```java
MDC.put("ordem_servico_id", "123");
log.info("ordem_servico_status_alterada");
MDC.remove("ordem_servico_id");
```

O encoder inclui os campos do MDC no JSON produzido.

Os valores não devem ficar ativos indefinidamente. Caso permaneçam no MDC, podem aparecer incorretamente em logs de outras operações executadas pela mesma thread.

Por esse motivo, a manipulação direta do MDC foi centralizada na classe:

```text
src/main/java/br/com/autoflow/adapters/outbound/observability/OrdemServicoLogContext.java
```

A classe implementa `AutoCloseable` e usa `try-with-resources`:

```java
try (OrdemServicoLogContext ignored = OrdemServicoLogContext.forStatusChange(
        os.getIdOs(),
        statusAntigo,
        os.getStatusOS(),
        "cancelamento_automatico_por_falta_de_aprovacao")) {
    log.info("ordem_servico_status_alterada");
}
```

Ao finalizar o bloco, mesmo em caso de exceção, os campos são removidos automaticamente:

- `ordem_servico_id`;
- `status_anterior`;
- `status_novo`;
- `motivo`.

Essa abordagem evita repetição de código e reduz o risco de vazamento de contexto entre operações.

## Correlation IDs

A classe:

```text
src/main/java/br/com/autoflow/adapters/outbound/observability/RequestCorrelationFilter.java
```

intercepta todas as requisições HTTP e adiciona os seguintes identificadores:

- `X-Request-ID`;
- `X-Trace-ID`.

### Request ID

O Request ID identifica uma única requisição HTTP.

O filtro verifica se o cliente enviou `X-Request-ID`. Caso o cabeçalho não exista ou seja inválido, gera um UUID.

Exemplo:

```text
X-Request-ID: 5bde7c21-3ab7-4e12-b51d-9c4837b34cd1
```

Com esse valor, é possível localizar todos os logs relacionados à mesma requisição.

### Trace ID

O Trace ID identifica uma operação distribuída que pode atravessar vários componentes.

Exemplo:

```text
Cliente → API Gateway → AutoFlow → banco de dados
```

Todos os componentes envolvidos devem receber e propagar o mesmo Trace ID. Assim, uma operação pode ser acompanhada mesmo quando passa por serviços diferentes.

A implementação atual gera ou aceita o Trace ID no filtro HTTP. O rastreamento distribuído completo será ampliado na próxima etapa com OpenTelemetry ou pelo agente da plataforma de observabilidade escolhida.

### Cabeçalhos devolvidos ao cliente

Os identificadores gerados são devolvidos na resposta HTTP:

```text
X-Request-ID: 5bde7c21-3ab7-4e12-b51d-9c4837b34cd1
X-Trace-ID: a91c5d03-e7d1-4ab8-8126-b7153cb62aa1
```

Isso permite que suporte ou usuários informem o Request ID em caso de erro. A plataforma pode localizar exatamente aquela execução nos logs.

## Log de requisição HTTP

Ao concluir uma requisição, o filtro registra um evento com os seguintes campos:

```json
{
  "message": "http_request_completed",
  "http_method": "PATCH",
  "http_path": "/ordens-servico/123/status",
  "http_status": "200",
  "duration_ms": "42",
  "request_id": "5bde7c21-3ab7-4e12-b51d-9c4837b34cd1",
  "trace_id": "a91c5d03-e7d1-4ab8-8126-b7153cb62aa1"
}
```

Esses dados permitem:

- detectar endpoints lentos;
- contar respostas por status HTTP;
- identificar um volume incomum de erros `5xx`;
- correlacionar logs durante um diagnóstico;
- criar alertas baseados em latência ou erro.

## Logs de negócio das Ordens de Serviço

As alterações automáticas de status das Ordens de Serviço são registradas como:

```json
{
  "message": "ordem_servico_status_alterada",
  "ordem_servico_id": "e5f45c3a-46fc-4c89-a59e-6d10b5ddc1ea",
  "status_anterior": "AGUARDANDO_APROVACAO",
  "status_novo": "CANCELADA",
  "motivo": "cancelamento_automatico_por_falta_de_aprovacao"
}
```

Outro exemplo:

```json
{
  "message": "ordem_servico_status_alterada",
  "ordem_servico_id": "b9fbe7a8-28d8-4ca4-8ed5-e76a193b01bc",
  "status_anterior": "AGUARDANDO_APROVACAO",
  "status_novo": "ABANDONADO",
  "motivo": "abandono_tecnico_por_inatividade"
}
```

Usar um mesmo nome de evento facilita criar painéis e filtros para todas as mudanças de status.

## Boas práticas adotadas

- Mensagens de evento estáveis e previsíveis.
- Dados estruturados em campos separados do texto da mensagem.
- Nomes consistentes para os campos.
- Identificadores de requisição para rastreamento.
- Remoção automática dos campos temporários do MDC.
- Registro de método, endpoint, status e duração.
- Sanitização dos cabeçalhos de correlação recebidos.
- Remoção da impressão de senha codificada no startup da aplicação.

## Boas práticas que devem ser preservadas

- Não registrar senha, token JWT ou segredo de API.
- Não registrar CPF, cartão de crédito ou dados bancários completos.
- Não registrar o corpo completo da requisição sem necessidade.
- Não usar `System.out.println` para logs operacionais.
- Não criar um log separado para cada item de grandes lotes.
- Não registrar objetos de domínio inteiros.
- Não colocar informações pessoais desnecessárias em dashboards.
- Usar `WARN` para situações recuperáveis e `ERROR` para falhas que exigem intervenção.
- Usar logs com baixa cardinalidade em métricas. Identificadores de requisição devem permanecer como logs ou traces, não como agregações numéricas.

## Diferença entre logs, métricas e traces

### Logs

Respondem **o que aconteceu**.

Exemplo:

```text
Uma OS foi cancelada automaticamente às 10:15.
```

### Métricas

Respondem **quanto aconteceu ao longo do tempo**.

Exemplos:

- número de requisições por segundo;
- latência média;
- quantidade de erros `5xx`;
- uso de CPU;
- volume diário de Ordens de Serviço.

### Traces

Respondem **como uma requisição percorreu os componentes**.

Exemplo:

```text
API Gateway → AutoFlow → PostgreSQL
```

Logs estruturados são a primeira base da observabilidade. Métricas e traces completos devem ser implementados nas próximas etapas do projeto.
