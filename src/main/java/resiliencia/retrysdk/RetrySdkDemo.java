package resiliencia.retrysdk;

import static resiliencia.common.Console.say;
import static resiliencia.common.Console.section;
import static resiliencia.common.Console.title;

import resiliencia.retrysdk.after.Multidao;
import resiliencia.retrysdk.after.Multidao.Estrategia;
import resiliencia.retrysdk.before.RetryImediato;
import resiliencia.retrysdk.modern.ClienteResiliente;
import resiliencia.retrysdk.modern.ClienteResiliente.Politica;
import resiliencia.retrysdk.modern.ClienteResiliente.Resposta;
import resiliencia.common.Checks;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * Demo de retry com backoff exponencial, jitter e chave de idempotência em um SDK, em 4 cenários.
 * Acompanhe a saída junto com docs/nivel-2/06-retry-sdk.
 */
public class RetrySdkDemo {

    public static void main(String[] args) {
        Locale.setDefault(Locale.forLanguageTag("pt-BR"));
        scenario1_before();
        scenario2_crowd();
        scenario3_policy();
        scenario4_idempotency();
    }

    static void scenario1_before() {
        title("Cenário 1 — Antes: o retry imediato repete tudo, até o que nunca vai funcionar");
        int[] chamadas = {0};
        try {
            RetryImediato.tentar(5, () -> {
                chamadas[0]++;
                throw new IllegalArgumentException("400: cartão inválido");
            });
        } catch (IllegalArgumentException e) {
            say("%s → o servidor recebeu %d chamadas idênticas e recusou todas", e.getMessage(), chamadas[0]);
        }
        Checks.equal(5, chamadas[0], "antes: o retry imediato repete 5 vezes até um 400");
        say("com um 503, as 5 tentativas acontecem em microssegundos, sobre um servidor que acabou de cair.");
    }

    static void scenario2_crowd() {
        title("Cenário 2 — 200 clientes falharam juntos e fazem 3 retentativas: picos ou carga espalhada?");
        java.util.Map<Estrategia, Integer> picos = new java.util.EnumMap<>(Estrategia.class);
        for (Estrategia e : Estrategia.values()) {
            int[] baldes = Multidao.tentativasPorBalde(200, 4, e, 7);
            int pico = 0;
            for (int b : baldes) pico = Math.max(pico, b);
            picos.put(e, pico);
            Checks.equal(600, java.util.Arrays.stream(baldes).sum(), "multidão: 200 clientes × 3 retentativas, nenhuma perdida (" + e + ")");
            if (e == Estrategia.BACKOFF) {
                Checks.equal(List.of(200, 200, 200), List.of(baldes[2], baldes[6], baldes[14]),
                        "backoff sem jitter: as 3 ondas voltam juntas em 200, 600 e 1400 ms");
            }
            int maximo = pico;
            section(e + " — pico de " + pico + " retentativas em 100 ms");
            for (int i = 0; i < baldes.length; i++) {
                if (baldes[i] == 0) continue;
                say("%4d ms %s %d", i * 100, "█".repeat(Math.max(1, baldes[i] * 40 / maximo)), baldes[i]);
            }
        }
        Checks.equal(List.of(600, 200, 154), List.of(picos.get(Estrategia.IMEDIATO), picos.get(Estrategia.BACKOFF), picos.get(Estrategia.BACKOFF_COM_JITTER)),
                "multidão: picos 600, 200 e 154 (jitter semeado com 7)");
        say("o backoff sem jitter apenas empurra a multidão: ela volta junta, em ondas. Com jitter o pico cai e as ondas somem.");
    }

    static void scenario3_policy() {
        title("Cenário 3 — Java moderno: política explícita, só repete o que adianta");
        var politica = new Politica(5, 100, 1_600, 2_000);
        List<String> resumos = new ArrayList<>();
        for (var roteiro : List.<List<Resposta>>of(
                List.of(new Resposta.Retentavel(503), new Resposta.Retentavel(429), new Resposta.Ok("pago")),
                List.of(new Resposta.Definitivo(422, "cartão recusado")),
                List.of(new Resposta.Retentavel(503), new Resposta.Retentavel(503), new Resposta.Retentavel(503), new Resposta.Retentavel(503), new Resposta.Retentavel(503)))) {
            int[] n = {0};
            List<Long> esperas = new ArrayList<>();
            var r = ClienteResiliente.executar(t -> roteiro.get(Math.min(n[0]++, roteiro.size() - 1)), politica, esperas::add, new Random(3));
            say("%d tentativa(s), esperou %d ms, parou por: %s | esperas %s", r.tentativas(), r.esperadoMs(), r.motivoDeParada(), esperas);
            Checks.equal(r.esperadoMs(), esperas.stream().mapToLong(Long::longValue).sum(), "moderno: o tempo esperado é a soma das esperas");
            for (int i = 0; i < esperas.size(); i++) {
                long teto = Math.min(politica.tetoMs(), politica.baseMs() << i);
                Checks.that(esperas.get(i) >= 0 && esperas.get(i) < teto, "moderno: cada espera com jitter fica entre 0 e o teto exponencial");
            }
            resumos.add(r.tentativas() + " " + r.motivoDeParada() + " " + esperas);
        }
        Checks.equal(List.of("3 sucesso [7, 13]", "1 erro definitivo: não adianta repetir []", "5 tentativas esgotadas [7, 13, 307, 181]"), resumos,
                "moderno: repete 503/429, para no 422 e no limite de tentativas (jitter semeado com 3)");
    }

    static void scenario4_idempotency() {
        title("Cenário 4 — O timeout depois de processar: sem chave, o cliente é cobrado duas vezes");
        List<String> cobrancas = new ArrayList<>();
        for (boolean comChave : new boolean[]{false, true}) {
            var servidor = new Servidor(true);
            int[] n = {0};
            var r = ClienteResiliente.executar(t -> {
                String comprovante = servidor.cobrar(comChave ? t.chaveIdempotencia() : null);
                return n[0]++ == 0 ? new Resposta.Retentavel(504) : new Resposta.Ok(comprovante);   // a 1ª resposta se perde
            }, new Politica(3, 100, 1_000, 5_000), ms -> { }, new Random(5));
            String comprovante = ((Resposta.Ok) r.resposta()).corpo();
            say("%s → cobranças feitas pelo servidor: %d, comprovante %s", comChave ? "com Idempotency-Key" : "sem chave          ", servidor.cobrancasFeitas, comprovante);
            Checks.equal(2, r.tentativas(), "idempotência: o timeout leva a exatamente uma retentativa");
            cobrancas.add(servidor.cobrancasFeitas + " " + comprovante);
        }
        Checks.equal(List.of("2 cob-2", "1 cob-1"), cobrancas, "idempotência: sem chave cobra duas vezes, com a mesma chave cobra uma");
        say("repetir só é seguro quando a operação é idempotente: a chave é o que torna o retry de um POST seguro.");
    }
}
