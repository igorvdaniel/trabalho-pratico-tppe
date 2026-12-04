package supercompras;

import org.junit.Test;
import static org.junit.Assert.*;
import java.math.BigDecimal;
import java.util.*;

/** RN-08: compra, fail-over e preservação das listas em caso de falha. */
public class CompraRodadaTest {
    private static final String SKU = "LEI-0001";

    private static class MercadoFalso implements Mercado {
        final String nome;
        final Map<String, BigDecimal> precos = new HashMap<>();
        final List<String> tentativas;
        String protocolo = "PROTO-1";
        boolean indisponivel, falhaRuntime, falhaError, verificarMapas;
        Map<String, Integer> loteRecebido;
        Map<String, BigDecimal> precosRecebidos;

        MercadoFalso(String nome, String preco, List<String> tentativas) {
            this.nome = nome;
            this.tentativas = tentativas;
            precos.put(SKU, new BigDecimal(preco));
        }
        public String nome() { return nome; }
        public Map<String, BigDecimal> cotarPrecosUnitarios(Map<String, Integer> itens) {
            return precos;
        }
        public BigDecimal frete(Map<String, Integer> itens) { return BigDecimal.ZERO; }
        public String comprar(Map<String, Integer> itens, Map<String, BigDecimal> valores)
                throws MercadoIndisponivelException {
            tentativas.add(nome);
            loteRecebido = new HashMap<>(itens);
            precosRecebidos = new HashMap<>(valores);
            if (verificarMapas) {
                assertThrows(UnsupportedOperationException.class, () -> itens.put(SKU, 99));
                assertThrows(UnsupportedOperationException.class, () -> valores.put(SKU, BigDecimal.ZERO));
            }
            if (indisponivel) throw new MercadoIndisponivelException("Falha simulada");
            if (falhaRuntime) throw new IllegalStateException("Falha simulada");
            if (falhaError) throw new AssertionError("Erro simulado");
            return protocolo;
        }
    }

    private static class RepositorioMemoria implements PedidoRepositorio {
        final List<Pedido> pedidos = new ArrayList<>();
        public void salvar(Pedido pedido) { pedidos.add(pedido); }
        public List<Pedido> buscarPorComprador(String id) {
            return pedidos.stream().filter(p -> p.getCompradorId().equals(id)).toList();
        }
    }

    private SistemaCompras sistema(RepositorioMemoria repo, Mercado... mercados) {
        SistemaCompras sistema = new SistemaCompras(List.of(mercados), repo);
        sistema.receberLista("ana", Map.of(SKU, 2));
        return sistema;
    }

    @Test
    public void compra_sucessoNaoTentaOutrosMercados() {
        List<String> tentativas = new ArrayList<>();
        MercadoFalso barato = new MercadoFalso("Barato", "2.00", tentativas);
        MercadoFalso caro = new MercadoFalso("Caro", "3.00", tentativas);
        ResultadoRodada resultado = sistema(new RepositorioMemoria(), caro, barato).fecharRodada();
        assertEquals(List.of("Barato"), tentativas);
        assertEquals("Barato", resultado.getMercadoVencedor());
        assertEquals("PROTO-1", resultado.getProtocolo());
    }

    @Test
    public void compra_failoverSegueOrdemDePrecoENome() {
        List<String> tentativas = new ArrayList<>();
        MercadoFalso a = new MercadoFalso("A", "2.00", tentativas);
        MercadoFalso b = new MercadoFalso("B", "2.00", tentativas);
        MercadoFalso c = new MercadoFalso("C", "3.00", tentativas);
        MercadoFalso d = new MercadoFalso("D", "4.00", tentativas);
        a.indisponivel = true;
        b.falhaRuntime = true;
        c.protocolo = "PROTO-C";
        ResultadoRodada resultado = sistema(new RepositorioMemoria(), d, b, c, a).fecharRodada();
        assertEquals(List.of("A", "B", "C"), tentativas);
        assertEquals("C", resultado.getMercadoVencedor());
        assertEquals("PROTO-C", resultado.getProtocolo());
        assertEquals(new BigDecimal("6.00"), resultado.getTotalLote());
    }

    @Test
    public void compra_rejeitaProtocolosNuloVazioEEmBranco() {
        for (String protocolo : Arrays.asList(null, "", "  \t")) {
            List<String> tentativas = new ArrayList<>();
            MercadoFalso a = new MercadoFalso("A", "2.00", tentativas);
            MercadoFalso b = new MercadoFalso("B", "3.00", tentativas);
            a.protocolo = protocolo;
            ResultadoRodada resultado = sistema(new RepositorioMemoria(), a, b).fecharRodada();
            assertEquals(List.of("A", "B"), tentativas);
            assertEquals("B", resultado.getMercadoVencedor());
        }
    }

    @Test
    public void compra_todasFalhamMantemListasParaNovaTentativa() {
        List<String> tentativas = new ArrayList<>();
        MercadoFalso a = new MercadoFalso("A", "2.00", tentativas);
        MercadoFalso b = new MercadoFalso("B", "3.00", tentativas);
        a.indisponivel = true;
        b.protocolo = null;
        RepositorioMemoria repo = new RepositorioMemoria();
        SistemaCompras sistema = sistema(repo, a, b);
        assertThrows(CompraNaoRealizadaException.class, sistema::fecharRodada);
        assertEquals(List.of("A", "B"), tentativas);
        assertTrue(repo.pedidos.isEmpty());
        a.indisponivel = false;
        ResultadoRodada resultado = sistema.fecharRodada();
        assertEquals(List.of("A", "B", "A"), tentativas);
        assertEquals(Map.of(SKU, 2), resultado.getPedidos().get(0).getItens());
        assertEquals(1, repo.pedidos.size());
    }

    @Test
    public void compra_semCotacaoValidaMantemListas() {
        List<String> tentativas = new ArrayList<>();
        MercadoFalso a = new MercadoFalso("A", "0.00", tentativas);
        RepositorioMemoria repo = new RepositorioMemoria();
        SistemaCompras sistema = sistema(repo, a);
        assertThrows(SemCotacaoValidaException.class, sistema::fecharRodada);
        assertTrue(tentativas.isEmpty());
        assertTrue(repo.pedidos.isEmpty());
        a.precos.put(SKU, new BigDecimal("2.00"));
        assertEquals(Map.of(SKU, 2), sistema.fecharRodada().getPedidos().get(0).getItens());
    }

    @Test
    public void compra_errorPropagaSemFailover() {
        List<String> tentativas = new ArrayList<>();
        MercadoFalso a = new MercadoFalso("A", "2.00", tentativas);
        MercadoFalso b = new MercadoFalso("B", "3.00", tentativas);
        a.falhaError = true;
        RepositorioMemoria repo = new RepositorioMemoria();
        SistemaCompras sistema = sistema(repo, a, b);
        assertThrows(AssertionError.class, sistema::fecharRodada);
        assertEquals(List.of("A"), tentativas);
        assertTrue(repo.pedidos.isEmpty());
    }

    @Test
    public void compra_recebeLoteEPrecosImutaveisSemSkusExtras() {
        MercadoFalso a = new MercadoFalso("A", "2.00", new ArrayList<>());
        a.precos.put("ARR-0002", new BigDecimal("9.00"));
        a.verificarMapas = true;
        SistemaCompras sistema = sistema(new RepositorioMemoria(), a);
        sistema.receberLista("bia", Map.of(SKU, 3));
        sistema.fecharRodada();
        assertEquals(Map.of(SKU, 5), a.loteRecebido);
        assertEquals(Map.of(SKU, new BigDecimal("2.00")), a.precosRecebidos);
    }

    @Test
    public void compra_usaCopiaDosPrecosAnteriorAMutacao() {
        List<String> tentativas = new ArrayList<>();
        MercadoFalso a = new MercadoFalso("A", "2.00", tentativas) {
            @Override public BigDecimal frete(Map<String, Integer> itens) {
                precos.put(SKU, new BigDecimal("99.00"));
                return BigDecimal.ZERO;
            }
        };
        sistema(new RepositorioMemoria(), a).fecharRodada();
        assertEquals(Map.of(SKU, new BigDecimal("2.00")), a.precosRecebidos);
    }
}
