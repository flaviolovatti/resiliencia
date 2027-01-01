package resiliencia.tokenbucket;

import static resiliencia.common.Console.title;

import resiliencia.common.Checks;

import resiliencia.ratelimiting.ApiGateway;
import resiliencia.ratelimiting.Decision;
import resiliencia.ratelimiting.FakeClock;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Demo do rate limiter Token Bucket em 4 cenários.
 * Rode este main e acompanhe a saída junto com o diagrama em docs/nivel-1/01-rate-limiter-token-bucket.html.
 */
public class TokenBucketDemo {

    public static void main(String[] args) throws Exception {
        scenario1_burstAndRefill();
        scenario2_perClientIsolation();
        scenario3_weightedRequests();
        scenario4_concurrency();
    }

    /** Capacidade 5, refill 1 token/s: rajada inicial, bloqueio e recuperação ao longo do tempo. */
    static void scenario1_burstAndRefill() {
        title("Cenário 1 — Rajada e reposição (capacidade=5, taxa=1 token/s)");
        FakeClock clock = new FakeClock();
        ApiGateway gateway = new ApiGateway(
                new TokenBucketRateLimiter(5, 1.0, clock),
                req -> "OK " + req.path());

        log(clock, "Cliente dispara 7 requisições de uma vez (balde começa cheio):");
        List<ApiGateway.Response> burst = new ArrayList<>();
        for (int i = 1; i <= 7; i++) {
            burst.add(send(clock, gateway, "alice", i));
        }
        Checks.equal(List.of(200, 200, 200, 200, 200, 429, 429), burst.stream().map(ApiGateway.Response::status).toList(),
                "balde cheio de 5: as 5 primeiras passam, a 6ª e a 7ª recebem 429");
        Checks.equal("0", burst.get(4).headers().get("X-RateLimit-Remaining"), "a req #5 esvazia o balde");

        clock.advance(Duration.ofMillis(2500));
        log(clock, "Passaram 2,5s -> pingaram 2,5 tokens. Envia mais 3:");
        List<ApiGateway.Response> refill = new ArrayList<>();
        for (int i = 8; i <= 10; i++) {
            refill.add(send(clock, gateway, "alice", i));
        }
        Checks.equal(List.of(200, 200, 429), refill.stream().map(ApiGateway.Response::status).toList(),
                "2,5 tokens pingados: passam 2 inteiros, o meio token que sobra não paga a 3ª");
        Checks.equal("1", refill.get(2).headers().get("Retry-After"), "falta 0,5 token: 0,5 s arredondado para 1 s");

        clock.advance(Duration.ofSeconds(60));
        log(clock, "Ocioso por 60s -> balde enche, mas NUNCA passa da capacidade (5):");
        int afterIdle = 0;
        for (int i = 11; i <= 16; i++) {
            if (send(clock, gateway, "alice", i).status() == 200) afterIdle++;
        }
        Checks.equal(5, afterIdle, "60 s ocioso enchem o balde só até a capacidade, não até 60");
    }

    /** Cada cliente tem seu próprio balde: o abuso de um não afeta o outro. */
    static void scenario2_perClientIsolation() {
        title("Cenário 2 — Isolamento por cliente (capacidade=3, taxa=1 token/s)");
        FakeClock clock = new FakeClock();
        TokenBucketRateLimiter limiter = new TokenBucketRateLimiter(3, 1.0, clock);
        ApiGateway gateway = new ApiGateway(limiter, req -> "OK");

        log(clock, "alice esgota a cota dela:");
        int aliceOk = 0, bobOk = 0;
        for (int i = 1; i <= 5; i++) if (send(clock, gateway, "alice", i).status() == 200) aliceOk++;
        log(clock, "bob continua com o balde cheio:");
        for (int i = 1; i <= 2; i++) if (send(clock, gateway, "bob", i).status() == 200) bobOk++;
        Checks.equal(3, aliceOk, "alice gasta a cota de 3");
        Checks.equal(2, bobOk, "o abuso de alice não tira nada do balde de bob");
        Checks.equal(2, limiter.trackedClients(), "um balde por cliente");
        log(clock, "Baldes em memória: " + limiter.trackedClients());
    }

    /** Requisições podem custar mais de 1 token (ex.: endpoint de export pesado). */
    static void scenario3_weightedRequests() {
        title("Cenário 3 — Requisições com peso (capacidade=10, taxa=2 tokens/s)");
        FakeClock clock = new FakeClock();
        TokenBucketRateLimiter limiter = new TokenBucketRateLimiter(10, 2.0, clock);

        Checks.that(consume(clock, limiter, "GET /items        (custo 1)", 1).allowed(), "custo 1 com 10 tokens passa");
        Checks.that(consume(clock, limiter, "POST /export      (custo 8)", 8).allowed(), "custo 8 com 9 tokens passa");
        Decision denied = consume(clock, limiter, "POST /export      (custo 8)", 8);
        Checks.that(!denied.allowed(), "custo 8 com 1 token é negado");
        Checks.equal(3500L, denied.retryAfter().toMillis(), "faltam 7 tokens a 2 por segundo: 3,5 s");
        clock.advance(Duration.ofSeconds(3));
        log(clock, "Passaram 3s -> +6 tokens");
        Decision stillShort = consume(clock, limiter, "POST /export      (custo 8)", 8);
        Checks.that(!stillShort.allowed() && stillShort.remaining() == 7, "3 s depois há 7 tokens, ainda 1 a menos que o custo");
    }

    /**
     * 8 threads x 25 requisições = 200 tentativas simultâneas no MESMO balde, com o tempo
     * congelado. Se a implementação for thread-safe, exatamente 50 (a capacidade) passam.
     * Sem o synchronized, duas threads poderiam ler "tokens = 1" ao mesmo tempo e ambas consumir.
     */
    static void scenario4_concurrency() throws InterruptedException {
        title("Cenário 4 — Concorrência (capacidade=50, 8 threads x 25 requisições)");
        FakeClock clock = new FakeClock();   // tempo parado: nenhum token novo durante o teste
        TokenBucketRateLimiter limiter = new TokenBucketRateLimiter(50, 10.0, clock);

        int threads = 8, requestsPerThread = 25;
        AtomicInteger allowed = new AtomicInteger();
        AtomicInteger denied = new AtomicInteger();
        CountDownLatch start = new CountDownLatch(1);
        List<Runnable> tasks = new ArrayList<>();

        for (int t = 0; t < threads; t++) {
            tasks.add(() -> {
                try {
                    start.await();          // todas largam juntas para maximizar a disputa
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
                for (int i = 0; i < requestsPerThread; i++) {
                    if (limiter.tryAcquire("hot-client").allowed()) allowed.incrementAndGet();
                    else denied.incrementAndGet();
                }
            });
        }

        try (ExecutorService pool = Executors.newFixedThreadPool(threads)) {
            tasks.forEach(pool::submit);
            start.countDown();
        } // close() aguarda todas as tarefas terminarem

        System.out.printf("  Tentativas: %d | Liberadas: %d | Negadas: %d -> %s%n",
                threads * requestsPerThread, allowed.get(), denied.get(),
                allowed.get() == 50 ? "OK, nenhum token gasto duas vezes" : "ERRO de concorrência!");
        Checks.equal(50, allowed.get(), "com o tempo parado, passam exatamente os 50 tokens da capacidade");
        Checks.equal(150, denied.get(), "as outras 150 tentativas são negadas");
    }

    // ---------- helpers de saída ----------

    private static ApiGateway.Response send(FakeClock clock, ApiGateway gateway, String client, int n) {
        ApiGateway.Response resp = gateway.handle(new ApiGateway.Request(client, "/orders"));
        System.out.printf("  t=%5.1fs  %-5s req #%-2d -> %s%n", clock.elapsedSeconds(), client, n, resp);
        return resp;
    }

    private static Decision consume(FakeClock clock, TokenBucketRateLimiter limiter, String label, int cost) {
        Decision d = limiter.tryAcquire("carol", cost);
        System.out.printf("  t=%5.1fs  %s -> %s (restam %d%s)%n",
                clock.elapsedSeconds(), label, d.allowed() ? "LIBERADA" : "NEGADA  ",
                d.remaining(),
                d.allowed() ? "" : ", tente em " + d.retryAfter().toMillis() + "ms");
        return d;
    }

    private static void log(FakeClock clock, String msg) {
        System.out.printf("  t=%5.1fs  » %s%n", clock.elapsedSeconds(), msg);
    }
}
