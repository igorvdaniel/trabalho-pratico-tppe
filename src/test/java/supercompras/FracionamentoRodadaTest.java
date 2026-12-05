package supercompras;

import org.junit.Test;
import static org.junit.Assert.*;
import java.math.BigDecimal;
import java.util.*;

public class FracionamentoRodadaTest {
    private static final String LEITE = "LEI-0001";
    private static final String ARROZ = "ARR-0002";

    private SistemaCompras sistema(Map<String, BigDecimal> precos, String frete) {
        Mercado mercado = new Mercado() {
            public String nome() { return "Mercado Teste"; }
            public Map<String, BigDecimal> cotarPrecosUnitarios(Map<String, Integer> itens) { return precos; }
            public BigDecimal frete(Map<String, Integer> itens) { return new BigDecimal(frete); }
            public String comprar(Map<String, Integer> itens, Map<String, BigDecimal> valores) { return "PROTO-1"; }
        };
        PedidoRepositorio repo = new PedidoRepositorio() {
            public void salvar(Pedido pedido) { }
            public List<Pedido> buscarPorComprador(String id) { return List.of(); }
        };
        return new SistemaCompras(List.of(mercado), repo);
    }

    private Pedido pedido(ResultadoRodada resultado, String id) {
        return resultado.getPedidos().stream().filter(p -> p.getCompradorId().equals(id)).findFirst().orElseThrow();
    }

    private void valor(String esperado, BigDecimal atual) {
        // BigDecimal.equals também verifica a escala (RN-09).
        assertEquals(new BigDecimal(esperado), atual);
    }

    @Test
    public void fracionamento_maiorRestoDistribuiCentavosPorQuantidade() {
        SistemaCompras s = sistema(Map.of(LEITE, new BigDecimal("1.4286")), "0.00");
        s.receberLista("caio", Map.of(LEITE, 4));
        s.receberLista("bia", Map.of(LEITE, 2));
        s.receberLista("ana", Map.of(LEITE, 1));
        ResultadoRodada r = s.fecharRodada();
        valor("1.43", pedido(r, "ana").getValoresPorSku().get(LEITE));
        valor("2.86", pedido(r, "bia").getValoresPorSku().get(LEITE));
        valor("5.71", pedido(r, "caio").getValoresPorSku().get(LEITE));
        valor("10.00", r.getTotalLote());
    }

    @Test
    public void fracionamento_empateDeRestoFavoreceMenorId() {
        SistemaCompras s = sistema(Map.of(LEITE, new BigDecimal("0.015")), "0.00");
        s.receberLista("bia", Map.of(LEITE, 1));
        s.receberLista("ana", Map.of(LEITE, 1));
        ResultadoRodada r = s.fecharRodada();
        valor("0.02", pedido(r, "ana").getValoresPorSku().get(LEITE));
        valor("0.01", pedido(r, "bia").getValoresPorSku().get(LEITE));
        valor("0.03", r.getTotalLote());
    }

    @Test
    public void frete_eProporcionalAoSubtotalNaoAQuantidade() {
        SistemaCompras s = sistema(Map.of(LEITE, new BigDecimal("2.00"), ARROZ, new BigDecimal("8.00")), "5.00");
        s.receberLista("ana", Map.of(LEITE, 1));
        s.receberLista("bia", Map.of(ARROZ, 1));
        ResultadoRodada r = s.fecharRodada();
        valor("1.00", pedido(r, "ana").getFrete());
        valor("4.00", pedido(r, "bia").getFrete());
        valor("3.00", pedido(r, "ana").getTotal());
        valor("12.00", pedido(r, "bia").getTotal());
        valor("15.00", r.getTotalLote());
    }

    @Test
    public void frete_maiorRestoEdesempateAlfabetico() {
        SistemaCompras s = sistema(Map.of(LEITE, new BigDecimal("1.00")), "0.02");
        s.receberLista("caio", Map.of(LEITE, 2));
        s.receberLista("bia", Map.of(LEITE, 1));
        s.receberLista("ana", Map.of(LEITE, 1));
        ResultadoRodada r = s.fecharRodada();
        valor("0.01", pedido(r, "ana").getFrete());
        valor("0.00", pedido(r, "bia").getFrete());
        valor("0.01", pedido(r, "caio").getFrete());
        valor("4.02", r.getTotalLote());
    }

    @Test
    public void fracionamento_conservaCadaSkuEtotalDoLote() {
        SistemaCompras s = sistema(Map.of(LEITE, new BigDecimal("0.335"), ARROZ, new BigDecimal("2.505")), "0.05");
        s.receberLista("bia", Map.of(LEITE, 2, ARROZ, 1));
        s.receberLista("ana", Map.of(LEITE, 1));
        ResultadoRodada r = s.fecharRodada();
        Pedido ana = pedido(r, "ana"), bia = pedido(r, "bia");
        assertEquals(Map.of(LEITE, 1), ana.getItens());
        assertEquals(Map.of(LEITE, 2, ARROZ, 1), bia.getItens());
        assertEquals(Map.of(LEITE, new BigDecimal("0.33")), ana.getValoresPorSku());
        assertEquals(Map.of(LEITE, new BigDecimal("0.67"), ARROZ, new BigDecimal("2.50")), bia.getValoresPorSku());
        valor("0.33", ana.getSubtotal());
        valor("3.17", bia.getSubtotal());
        valor("0.00", ana.getFrete());
        valor("0.05", bia.getFrete());
        valor("0.33", ana.getTotal());
        valor("3.22", bia.getTotal());
        valor("3.55", r.getTotalLote());
        assertEquals(r.getTotalLote(), ana.getTotal().add(bia.getTotal()));
    }

    @Test
    public void resultado_pedidosOrdenadosComIdentificacaoCorreta() {
        SistemaCompras s = sistema(Map.of(LEITE, new BigDecimal("2.00")), "0.00");
        s.receberLista("bia", Map.of(LEITE, 1));
        s.receberLista("ana", Map.of(LEITE, 1));
        ResultadoRodada r = s.fecharRodada();
        assertEquals(List.of("ana", "bia"), r.getPedidos().stream().map(Pedido::getCompradorId).toList());
        for (Pedido p : r.getPedidos()) {
            assertEquals("PROTO-1-" + p.getCompradorId(), p.getId());
            assertEquals("PROTO-1", p.getProtocolo());
            assertEquals("Mercado Teste", p.getMercado());
        }
    }

    @Test
    public void resultado_compradorUnicoRecebeTodoValorEFreteComEscalaDois() {
        SistemaCompras s = sistema(Map.of(LEITE, new BigDecimal("2.505")), "1.005");
        s.receberLista("ana", Map.of(LEITE, 1));
        ResultadoRodada r = s.fecharRodada();
        assertEquals(1, r.getPedidos().size());
        Pedido p = pedido(r, "ana");
        valor("2.50", p.getValoresPorSku().get(LEITE));
        valor("2.50", p.getSubtotal());
        valor("1.00", p.getFrete());
        valor("3.50", p.getTotal());
        valor("3.50", r.getTotalLote());
    }
    @Test
    public void fracionamento_maiorRestoNaoSegueArredondamentoIndividual() {
        SistemaCompras s = sistema(Map.of(LEITE, new BigDecimal("0.014")), "0.00");
        s.receberLista("caio", Map.of(LEITE, 1));
        s.receberLista("bia", Map.of(LEITE, 1));
        s.receberLista("ana", Map.of(LEITE, 1));
        ResultadoRodada r = s.fecharRodada();
        valor("0.02", pedido(r, "ana").getValoresPorSku().get(LEITE));
        valor("0.01", pedido(r, "bia").getValoresPorSku().get(LEITE));
        valor("0.01", pedido(r, "caio").getValoresPorSku().get(LEITE));
        valor("0.04", r.getTotalLote());
        valor("0.04", r.getPedidos().stream().map(Pedido::getTotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add));
    }

    @Test
    public void resultado_colecoesRetornadasSaoImutaveis() {
        SistemaCompras s = sistema(Map.of(LEITE, new BigDecimal("2.00")), "0.00");
        s.receberLista("ana", Map.of(LEITE, 1));
        ResultadoRodada r = s.fecharRodada();
        Pedido p = pedido(r, "ana");
        assertThrows(UnsupportedOperationException.class, () -> p.getItens().put(LEITE, 9));
        assertThrows(UnsupportedOperationException.class,
                () -> p.getValoresPorSku().put(LEITE, BigDecimal.ZERO));
        assertThrows(UnsupportedOperationException.class, () -> r.getPedidos().clear());
    }

    // RN-10: encerramento da rodada e falhas de persistência.
    private static final String MERCADO = "Mercado Teste";
    private static final String PROTOCOLO = "PROTO-1";

    private static class MercadoFalso implements Mercado {
        int compras;
        public String nome() { return MERCADO; }
        public Map<String, BigDecimal> cotarPrecosUnitarios(Map<String, Integer> itens) {
            return Map.of(LEITE, new BigDecimal("2.00"));
        }
        public BigDecimal frete(Map<String, Integer> itens) {
            return new BigDecimal("0.00");
        }
        public String comprar(Map<String, Integer> itens, Map<String, BigDecimal> precos) {
            compras++;
            return PROTOCOLO;
        }
    }

    private static class RepositorioFalso implements PedidoRepositorio {
        final List<String> tentativas = new ArrayList<>();
        final List<Pedido> salvos = new ArrayList<>();
        final Map<String, RuntimeException> falhas = new HashMap<>();

        public void salvar(Pedido pedido) {
            String id = pedido.getCompradorId();
            tentativas.add(id);
            if (falhas.containsKey(id)) throw falhas.get(id);
            salvos.add(pedido);
        }

        public List<Pedido> buscarPorComprador(String id) {
            return salvos.stream().filter(p -> p.getCompradorId().equals(id)).toList();
        }
    }

    private SistemaCompras sistema(MercadoFalso mercado, RepositorioFalso repo) {
        return new SistemaCompras(List.of(mercado), repo);
    }

    private void enviarTresListas(SistemaCompras s) {
        s.receberLista("caio", Map.of(LEITE, 1));
        s.receberLista("bia", Map.of(LEITE, 1));
        s.receberLista("ana", Map.of(LEITE, 1));
    }

    @Test
    public void encerramento_semListasLancaIllegalStateException() {
        MercadoFalso mercado = new MercadoFalso();
        RepositorioFalso repo = new RepositorioFalso();
        SistemaCompras s = sistema(mercado, repo);
        assertThrows(IllegalStateException.class, s::fecharRodada);
        assertEquals(0, mercado.compras);
        assertTrue(repo.tentativas.isEmpty());
    }

    @Test
    public void encerramento_sucessoConsomeListasEPermiteNovaRodada() {
        MercadoFalso mercado = new MercadoFalso();
        RepositorioFalso repo = new RepositorioFalso();
        SistemaCompras s = sistema(mercado, repo);
        s.receberLista("ana", Map.of(LEITE, 1));
        s.fecharRodada();
        assertThrows(IllegalStateException.class, s::fecharRodada);
        assertEquals(1, mercado.compras);
        s.receberLista("ana", Map.of(LEITE, 2));
        ResultadoRodada segunda = s.fecharRodada();
        assertEquals(Map.of(LEITE, 2), segunda.getPedidos().get(0).getItens());
        assertEquals(2, mercado.compras);
    }

    @Test
    public void persistencia_salvaPedidosEmOrdemCrescente() {
        MercadoFalso mercado = new MercadoFalso();
        RepositorioFalso repo = new RepositorioFalso();
        SistemaCompras s = sistema(mercado, repo);
        enviarTresListas(s);
        s.fecharRodada();
        assertEquals(List.of("ana", "bia", "caio"), repo.tentativas);
        assertEquals(3, repo.salvos.size());
    }

    @Test
    public void persistencia_falhaNaoImpedeSalvarDemaisPedidos() {
        MercadoFalso mercado = new MercadoFalso();
        RepositorioFalso repo = new RepositorioFalso();
        repo.falhas.put("ana", new IllegalStateException("Falha simulada"));
        SistemaCompras s = sistema(mercado, repo);
        enviarTresListas(s);
        assertThrows(PersistenciaException.class, s::fecharRodada);
        assertEquals(List.of("ana", "bia", "caio"), repo.tentativas);
        assertEquals(List.of("bia", "caio"), repo.salvos.stream()
                .map(Pedido::getCompradorId).toList());
        assertEquals(1, mercado.compras);
    }

    @Test
    public void persistencia_excecaoPreservaContextoCausaESuprimidas() {
        MercadoFalso mercado = new MercadoFalso();
        RepositorioFalso repo = new RepositorioFalso();
        RuntimeException primeira = new IllegalStateException("Falha Ana");
        RuntimeException segunda = new IllegalArgumentException("Falha Bia");
        repo.falhas.put("ana", primeira);
        repo.falhas.put("bia", segunda);
        SistemaCompras s = sistema(mercado, repo);
        enviarTresListas(s);
        PersistenciaException erro = assertThrows(PersistenciaException.class, s::fecharRodada);
        assertTrue(erro.getMessage().contains(MERCADO));
        assertTrue(erro.getMessage().contains(PROTOCOLO));
        assertSame(primeira, erro.getCause());
        assertArrayEquals(new Throwable[]{segunda}, erro.getSuppressed());
        assertEquals(List.of("ana", "bia", "caio"), repo.tentativas);
        assertEquals(List.of("caio"), repo.salvos.stream().map(Pedido::getCompradorId).toList());
    }

    @Test
    public void encerramento_falhaDePersistenciaNaoPermiteRecomprarLote() {
        MercadoFalso mercado = new MercadoFalso();
        RepositorioFalso repo = new RepositorioFalso();
        repo.falhas.put("ana", new IllegalStateException("Falha simulada"));
        SistemaCompras s = sistema(mercado, repo);
        s.receberLista("ana", Map.of(LEITE, 1));
        assertThrows(PersistenciaException.class, s::fecharRodada);
        assertThrows(IllegalStateException.class, s::fecharRodada);
        assertEquals(1, mercado.compras);
        assertEquals(List.of("ana"), repo.tentativas);
        repo.falhas.clear();
        s.receberLista("ana", Map.of(LEITE, 3));
        ResultadoRodada nova = s.fecharRodada();
        assertEquals(Map.of(LEITE, 3), nova.getPedidos().get(0).getItens());
        assertEquals(2, mercado.compras);
    }
}
