# Caderno de Resiliência

Este é um dos cadernos de estudo da [Trilha dos cadernos](https://flaviolovatti.github.io/), que diz por onde começar e onde um continua o outro.

Um serviço que aguenta o dia ruim, em três níveis: limitar a entrada, falhar bem e viver sob carga, em Java puro e sem dependências. Cada exemplo tem:

- uma **demo executável** (`XxxDemo.java`) que roda as alternativas lado a lado e **falha** se qualquer afirmação dela deixar de valer;
- uma **página em `docs/`** com simulador interativo, diagramas, limites da técnica, técnicas vizinhas e perguntas de entrevista.

As páginas trazem cópias dos trechos marcados com `// <region>` nos arquivos Java, e o `scripts/check_docs.py` confere que as cópias continuam iguais ao código. Não há JUnit: a própria demo é o teste.

## Os três níveis

Estude na ordem: cada nível usa o que o anterior construiu. O [índice](https://flaviolovatti.github.io/resiliencia/) mostra o que você domina ao fim de cada nível e guarda, no seu navegador, quais exemplos você já estudou.

1. **Limitar a entrada**: antes de tudo, decidir quanto cada cliente pode pedir: três desenhos de limitador num processo e o mesmo limite valendo entre vários gateways.
2. **Falhar bem**: quando a dependência falha: repetir só o que vale a pena, sem manada, parar de chamar quem está doente e não deixar a falha de um contaminar todos.
3. **Viver sob carga**: quando a demanda passa do limite: recusar cedo, impedir que um cliente barulhento derrube os outros e ajustar a frota ao dia.

Antes deste caderno, ajuda o [load balancer](https://flaviolovatti.github.io/trafego-e-cache/nivel-1/01-load-balancer.html), para onde vai cada requisição. Depois dele, vêm o [chaos engineering](https://flaviolovatti.github.io/testes/nivel-3/10-chaos-engineering.html), que prova as defesas antes do dia ruim, e a [cell-based architecture](https://flaviolovatti.github.io/pagamentos-e-bancos/nivel-3/07-cells.html), com as mesmas defesas numa plataforma bancária.

## Como rodar

Requer JDK 25 ou mais recente. Não é preciso instalar o Maven: o wrapper (`./mvnw`) baixa a versão certa na primeira execução.

```bash
./mvnw -q compile exec:java                         # lista os exemplos
./mvnw -q compile exec:java -Dexec.args=3           # roda pelo número
./mvnw -q compile exec:java -Dexec.args=retry       # ou pelo id
```

Ou gere o jar uma vez e rode direto:

```bash
./mvnw -q package
java -jar target/resiliencia-1.0-SNAPSHOT.jar autoscaling
```

Na IDE, abra a pasta como projeto Maven (pelo `pom.xml`) e rode o `main` de qualquer `XxxDemo`. A saída das demos é em UTF-8; se os acentos saírem quebrados no terminal, rode com `-Dstdout.encoding=UTF-8`.

## Conferindo as páginas

As páginas são HTML estático, e os trechos de código e as saídas que elas mostram são cópias. Um script confere que elas continuam em dia com o código e entre si (Launcher, navegação, índice, README, links, regiões de código e saídas das demos):

```bash
python3 scripts/check_docs.py              # conferências estáticas
python3 scripts/check_docs.py --run        # também compila e compara as saídas mostradas com as das demos
python3 scripts/check_docs.py --siblings   # também os links para os outros cadernos, clonados ao lado
scripts/run_all.sh                         # roda todas as demos e falha se alguma der erro
```

O GitHub Actions (`.github/workflows/check.yml`) roda, a cada push, o `run_all.sh` e o `check_docs.py --run`. O `--siblings` precisa dos outros cadernos clonados ao lado e fica para rodar localmente.

## Exemplos

| # | Exemplo | Nível | Cenário | Código | Página |
|---|---|---|---|---|---|
| 01 | Rate limiter: token bucket | 1 · Limitar | Uma API que aceita rajadas até a capacidade e responde 429 sem token | `tokenbucket` | [página](docs/nivel-1/01-rate-limiter-token-bucket.html) |
| 02 | Rate limiter: sliding window | 1 · Limitar | Um limite de N requisições nos últimos W segundos, sem o pico na borda da janela fixa | `slidingwindow` | [página](docs/nivel-1/02-rate-limiter-sliding-window.html) |
| 03 | Rate limiter: leaky bucket | 1 · Limitar | Um backend protegido por vazão constante: excesso recusado ou enfileirado | `leakybucket` | [página](docs/nivel-1/03-rate-limiter-leaky-bucket.html) |
| 04 | Rate limiting distribuído entre gateways | 1 · Limitar | Um limite global aplicado por vários gateways | `distributed` | [página](docs/nivel-1/04-distributed-rate-limiting.html) |
| 05 | Retry com backoff | 2 · Falhar bem | Clientes que repetem chamadas sem efeito manada nem amplificação entre camadas | `retry` | [página](docs/nivel-2/05-retry-backoff.html) |
| 06 | Retry com backoff, jitter e idempotência | 2 · Falhar bem | SDK de cobranças diante de um servidor instável | `retrysdk` | [página](docs/nivel-2/06-retry-sdk) |
| 07 | Circuit breaker | 2 · Falhar bem | Uma dependência que falha em cascata e o /catalog que volta a ser atendido | `circuitbreaker` | [página](docs/nivel-2/07-circuit-breaker.html) |
| 08 | Bulkhead | 2 · Falhar bem | A mesma cascata do 06 contida por compartimentos por dependência | `bulkhead` | [página](docs/nivel-2/08-bulkhead.html) |
| 09 | Backpressure e load shedding | 3 · Sob carga | Um serviço acima da capacidade que escolhe o que descartar | `backpressure` | [página](docs/nivel-3/09-backpressure-load-shedding.html) |
| 10 | Multi-tenancy e isolamento | 3 · Sob carga | Tenants que dividem a plataforma sem o vizinho barulhento | `multitenancy` | [página](docs/nivel-3/10-multi-tenancy.html) |
| 11 | Autoscaling | 3 · Sob carga | Um dia de frota escalando minuto a minuto | `autoscaling` | [página](docs/nivel-3/11-autoscaling.html) |

O código de cada exemplo fica em `src/main/java/resiliencia/<pacote>`.

## Origem

Os onze exemplos vieram de dois cadernos, na reorganização por tema: dez do [system-design-learning](https://github.com/flaviolovatti/system-design-learning) (antes 01, 02, 03, 79, 08, 06, 07, 32, 63 e 70) e um do [design-pattern-learning](https://github.com/flaviolovatti/design-pattern-learning) (antes 51).
