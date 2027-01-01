package resiliencia;

import resiliencia.autoscaling.AutoscalingDemo;
import resiliencia.backpressure.BackpressureDemo;
import resiliencia.bulkhead.BulkheadDemo;
import resiliencia.circuitbreaker.CircuitBreakerDemo;
import resiliencia.distributed.DistributedRateLimitDemo;
import resiliencia.leakybucket.LeakyBucketDemo;
import resiliencia.multitenancy.MultiTenancyDemo;
import resiliencia.retry.RetryDemo;
import resiliencia.retrysdk.RetrySdkDemo;
import resiliencia.slidingwindow.SlidingWindowDemo;
import resiliencia.tokenbucket.TokenBucketDemo;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * Ponto de entrada único para todos os exemplos, na ordem de estudo.
 *
 * <pre>
 *   Launcher            lista os exemplos
 *   Launcher 3          roda o exemplo pelo número
 *   Launcher retry      roda o exemplo pelo id
 * </pre>
 *
 * Os exemplos estão em três níveis, e cada nível usa o que o anterior construiu:
 * 1 limitar a entrada, 2 falhar bem, 3 viver sob carga.
 * Cada exemplo traz as alternativas lado a lado num pacote só, e cada demo tem o seu próprio {@code main}
 * e pode ser rodada direto pela IDE.
 * Para adicionar um exemplo novo: crie o pacote com a classe {@code XxxDemo} e registre uma linha em {@link #EXAMPLES}.
 */
public final class Launcher {

    @FunctionalInterface
    interface Demo {
        void run(String[] args) throws Exception;
    }

    record Example(String number, String id, String title, String doc, Demo demo) {
    }

    static final List<Example> EXAMPLES = List.of(
            // Nível 1 · Limitar a entrada
            new Example("01", "token-bucket", "Rate limiter: token bucket", "nivel-1/01-rate-limiter-token-bucket.html", TokenBucketDemo::main),
            new Example("02", "sliding-window", "Rate limiter: sliding window", "nivel-1/02-rate-limiter-sliding-window.html", SlidingWindowDemo::main),
            new Example("03", "leaky-bucket", "Rate limiter: leaky bucket", "nivel-1/03-rate-limiter-leaky-bucket.html", LeakyBucketDemo::main),
            new Example("04", "distributed-rate-limit", "Rate limiting distribuído entre gateways", "nivel-1/04-distributed-rate-limiting.html", DistributedRateLimitDemo::main),
            // Nível 2 · Falhar bem
            new Example("05", "retry", "Retry com backoff", "nivel-2/05-retry-backoff.html", RetryDemo::main),
            new Example("06", "retry-sdk", "Retry com backoff, jitter e idempotência", "nivel-2/06-retry-sdk.html", RetrySdkDemo::main),
            new Example("07", "circuit-breaker", "Circuit breaker", "nivel-2/07-circuit-breaker.html", CircuitBreakerDemo::main),
            new Example("08", "bulkhead", "Bulkhead", "nivel-2/08-bulkhead.html", BulkheadDemo::main),
            // Nível 3 · Viver sob carga
            new Example("09", "backpressure", "Backpressure e load shedding", "nivel-3/09-backpressure-load-shedding.html", BackpressureDemo::main),
            new Example("10", "multi-tenancy", "Multi-tenancy e isolamento", "nivel-3/10-multi-tenancy.html", MultiTenancyDemo::main),
            new Example("11", "autoscaling", "Autoscaling", "nivel-3/11-autoscaling.html", AutoscalingDemo::main)
    );

    private Launcher() {
    }

    public static void main(String[] args) throws Exception {
        if (args.length == 0) {
            printList();
            return;
        }
        Optional<Example> found = find(args[0]);
        if (found.isEmpty()) {
            System.out.println("Exemplo não encontrado: " + args[0]);
            printList();
            System.exit(1);
        }
        Example e = found.get();
        System.out.printf("▶ %s %s  (página: docs/%s)%n", e.number(), e.title(), e.doc());
        e.demo().run(Arrays.copyOfRange(args, 1, args.length));
    }

    static Optional<Example> find(String key) {
        String k = key.toLowerCase();
        return EXAMPLES.stream()
                .filter(e -> e.number().equals(k) || e.id().equals(k) || String.valueOf(Integer.parseInt(e.number())).equals(k))
                .findFirst();
    }

    private static void printList() {
        System.out.println("Uso: Launcher <número|id>\n");
        for (Example e : EXAMPLES) {
            System.out.printf("  %s  %-20s %s%n", e.number(), e.id(), e.title());
        }
    }
}
