package supercompras;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.junit.Test;

/**
 * Caracterização do legado e testes de requisitos da primeira parte de
 * SistemaCompras.fecharRodada(): montagem do lote, cotação e escolha do mercado.
 */
public class FecharRodadaParte1Test {

    private static final String LEI = "LEI-0001";
    private static final String ARR = "ARR-0002";
    private static final String FEI = "FEI-0003";

    /** Mercado falso simples: devolve os preços/frete configurados e anota o lote recebido. */
    private static class MercadoFalso implements Mercado {
        private final String nome;
        private final Map<String, BigDecimal> precos = new HashMap<>();
        private BigDecimal frete = new BigDecimal("1.00");
        private String skuAlteradoNoFrete;
        private BigDecimal precoAlteradoNoFrete;
        private Throwable erroNaCotacao;
        private Throwable erroNoFrete;
        private boolean cotacaoNula;

        Map<String, Integer> loteRecebido; // guarda o lote que o sistema enviou na cotação
        boolean loteImutavel;
        int chamadasFrete;

        MercadoFalso(String nome) {
            this.nome = nome;
        }

        MercadoFalso preco(String sku, String valor) {
            this.precos.put(sku, new BigDecimal(valor));
            return this;
        }

        MercadoFalso frete(String valor) {
            this.frete = new BigDecimal(valor);
            return this;
        }

        MercadoFalso alterarPrecoNoFrete(String sku, String valor) {
            this.skuAlteradoNoFrete = sku;
            this.precoAlteradoNoFrete = new BigDecimal(valor);
            return this;
        }

        MercadoFalso freteNulo() {
            this.frete = null;
            return this;
        }

        MercadoFalso falhandoCom(Throwable erro) {
            this.erroNaCotacao = erro;
            return this;
        }

        MercadoFalso falhandoNoFrete(Throwable erro) {
            this.erroNoFrete = erro;
            return this;
        }

        MercadoFalso semCotacao() {
            this.cotacaoNula = true;
            return this;
        }

        MercadoFalso precoNulo(String sku) {
            this.precos.put(sku, null);
            return this;
        }

        @Override
        public String nome() {
            return nome;
        }

        @Override
        public Map<String, BigDecimal> cotarPrecosUnitarios(Map<String, Integer> itens)
                throws MercadoIndisponivelException {
            this.loteRecebido = new TreeMap<>(itens);
            try {
                String skuDeTeste = "__teste_imutabilidade__";
                while (itens.containsKey(skuDeTeste)) {
                    skuDeTeste += "_";
                }
                itens.put(skuDeTeste, 1);
                this.loteImutavel = false;
                itens.remove(skuDeTeste);
            } catch (UnsupportedOperationException e) {
                this.loteImutavel = true;
            }

            if (erroNaCotacao instanceof MercadoIndisponivelException e) {
                throw e;
            }
            if (erroNaCotacao instanceof RuntimeException e) {
                throw e;
            }
            if (erroNaCotacao instanceof Error e) {
                throw e;
            }
            return cotacaoNula ? null : precos;
        }

        @Override
        public BigDecimal frete(Map<String, Integer> itens) throws MercadoIndisponivelException {
            chamadasFrete++;
            if (erroNoFrete instanceof MercadoIndisponivelException e) {
                throw e;
            }
            if (erroNoFrete instanceof RuntimeException e) {
                throw e;
            }
            if (erroNoFrete instanceof Error e) {
                throw e;
            }
            if (skuAlteradoNoFrete != null) {
                precos.put(skuAlteradoNoFrete, precoAlteradoNoFrete);
            }
            return frete;
        }

        @Override
        public String comprar(Map<String, Integer> itens, Map<String, BigDecimal> precosUnitarios) {
            return "PROTO-" + nome;
        }
    }

    /** Repositório vazio: não salva nada, só evita precisar do banco H2 nestes testes. */
    private static class RepositorioVazio implements PedidoRepositorio {
        @Override
        public void salvar(Pedido pedido) {
        }

        @Override
        public List<Pedido> buscarPorComprador(String compradorId) {
            return List.of();
        }
    }

    private SistemaCompras criarSistema(Mercado... mercados) {
        return new SistemaCompras(List.of(mercados), new RepositorioVazio());
    }

    // CARACTERIZAÇÃO: comportamento do lote que já passa no legado.
    @Test
    public void lote_umaLista_enviaOsMesmosItensParaOMercado() {
        MercadoFalso alfa = new MercadoFalso("Alfa").preco(LEI, "2.00").preco(ARR, "3.00");
        SistemaCompras sistema = criarSistema(alfa);

        sistema.receberLista("ana", Map.of(LEI, 2, ARR, 1));
        sistema.fecharRodada();

        assertEquals(Map.of(LEI, 2, ARR, 1), alfa.loteRecebido);
    }

    @Test
    public void lote_listasComSkusDiferentes_fazUniaoDosSkus() {
        MercadoFalso alfa = new MercadoFalso("Alfa")
                .preco(LEI, "1.00").preco(ARR, "1.00").preco(FEI, "1.00");
        SistemaCompras sistema = criarSistema(alfa);

        sistema.receberLista("ana", Map.of(LEI, 2));
        sistema.receberLista("bia", Map.of(ARR, 3));
        sistema.receberLista("caio", Map.of(FEI, 4));
        sistema.fecharRodada();

        assertEquals(Map.of(LEI, 2, ARR, 3, FEI, 4), alfa.loteRecebido);
    }

    @Test
    public void lote_mesmoSkuEmVariasListas_somaAsQuantidades() {
        MercadoFalso alfa = new MercadoFalso("Alfa").preco(LEI, "1.00").preco(ARR, "1.00");
        SistemaCompras sistema = criarSistema(alfa);

        sistema.receberLista("ana", Map.of(LEI, 2, ARR, 1));
        sistema.receberLista("bia", Map.of(LEI, 3));
        sistema.receberLista("caio", Map.of(LEI, 10, ARR, 5));
        sistema.fecharRodada();

        assertEquals(Map.of(LEI, 15, ARR, 6), alfa.loteRecebido);
    }

    @Test
    public void lote_todosOsMercadosRecebemOMesmoLote() {
        MercadoFalso alfa = new MercadoFalso("Alfa").preco(LEI, "1.00").preco(ARR, "1.00");
        MercadoFalso beta = new MercadoFalso("Beta").preco(LEI, "2.00").preco(ARR, "2.00");
        SistemaCompras sistema = criarSistema(alfa, beta);

        sistema.receberLista("ana", Map.of(LEI, 2));
        sistema.receberLista("bia", Map.of(LEI, 3, ARR, 1));
        sistema.fecharRodada();

        assertEquals(Map.of(LEI, 5, ARR, 1), alfa.loteRecebido);
        assertEquals(alfa.loteRecebido, beta.loteRecebido);
    }

    // REQUISITO RN-03: começa vermelho até o lote enviado ser imutável.
    @Test
    public void lote_enviaLoteImutavelAoMercado() {
        MercadoFalso alfa = new MercadoFalso("Alfa").preco(LEI, "1.00");
        SistemaCompras sistema = criarSistema(alfa);

        sistema.receberLista("ana", Map.of(LEI, 1));
        sistema.fecharRodada();

        assertTrue(alfa.loteImutavel);
    }

    // CARACTERIZAÇÃO: cotação básica e falhas já descartadas pelo legado.
    @Test
    public void escolha_venceOMercadoComMenorTotalDoLote() {
        // Lote = {LEI: 5, ARR: 1}
        // Alfa: 5 * 1.00 + 1 * 4.00 =  9.00 (vence)
        // Beta: 5 * 2.00 + 1 * 1.00 = 11.00
        MercadoFalso alfa = new MercadoFalso("Alfa").preco(LEI, "1.00").preco(ARR, "4.00");
        MercadoFalso beta = new MercadoFalso("Beta").preco(LEI, "2.00").preco(ARR, "1.00");
        SistemaCompras sistema = criarSistema(beta, alfa);

        sistema.receberLista("ana", Map.of(LEI, 2, ARR, 1));
        sistema.receberLista("bia", Map.of(LEI, 3));
        ResultadoRodada resultado = sistema.fecharRodada();

        assertEquals("Alfa", resultado.getMercadoVencedor());
    }

    @Test
    public void escolha_mercadoIndisponivelEDescartado() {
        MercadoFalso fora = new MercadoFalso("Alfa")
                .preco(LEI, "1.00")
                .falhandoCom(new MercadoIndisponivelException("fora do ar"));
        MercadoFalso ok = new MercadoFalso("Beta").preco(LEI, "9.00");
        SistemaCompras sistema = criarSistema(fora, ok);

        sistema.receberLista("ana", Map.of(LEI, 1));
        ResultadoRodada resultado = sistema.fecharRodada();

        assertEquals("Beta", resultado.getMercadoVencedor());
    }

    @Test
    public void escolha_mercadoComRuntimeExceptionEDescartado() {
        MercadoFalso quebrado = new MercadoFalso("Alfa")
                .preco(LEI, "1.00")
                .falhandoCom(new IllegalStateException("erro interno"));
        MercadoFalso ok = new MercadoFalso("Beta").preco(LEI, "9.00");
        SistemaCompras sistema = criarSistema(quebrado, ok);

        sistema.receberLista("ana", Map.of(LEI, 1));
        ResultadoRodada resultado = sistema.fecharRodada();

        assertEquals("Beta", resultado.getMercadoVencedor());
    }

    // REQUISITOS RN-04 a RN-06: testes que especificam o comportamento esperado.
    @Test
    public void escolha_consideraFreteNaEscolhaDoMercado() {
        MercadoFalso alfa = new MercadoFalso("Alfa").preco(LEI, "4.00").frete("100.00");
        MercadoFalso beta = new MercadoFalso("Beta").preco(LEI, "5.00").frete("1.00");
        SistemaCompras sistema = criarSistema(alfa, beta);

        sistema.receberLista("ana", Map.of(LEI, 2));
        ResultadoRodada resultado = sistema.fecharRodada();

        assertEquals("Beta", resultado.getMercadoVencedor());
    }

    @Test
    public void cotacao_consultaFreteDeCadaMercado() {
        MercadoFalso alfa = new MercadoFalso("Alfa").preco(LEI, "1.00");
        MercadoFalso beta = new MercadoFalso("Beta").preco(LEI, "2.00");
        SistemaCompras sistema = criarSistema(alfa, beta);

        sistema.receberLista("ana", Map.of(LEI, 1));
        sistema.fecharRodada();

        assertEquals(1, alfa.chamadasFrete);
        assertEquals(1, beta.chamadasFrete);
    }

    @Test
    public void cotacao_copiaPrecosAntesDoMercadoAlterarOMapa() {
        MercadoFalso alfa = new MercadoFalso("Alfa")
                .preco(LEI, "1.00")
                .alterarPrecoNoFrete(LEI, "100.00");
        MercadoFalso beta = new MercadoFalso("Beta").preco(LEI, "2.00");
        SistemaCompras sistema = criarSistema(alfa, beta);

        sistema.receberLista("ana", Map.of(LEI, 1));
        ResultadoRodada resultado = sistema.fecharRodada();

        assertEquals("Alfa", resultado.getMercadoVencedor());
    }

    @Test
    public void cotacao_mercadoInvalidoRegistraAvisoSemDadosDoMercado() {
        MercadoFalso invalido = new MercadoFalso("Nome\nmalicioso").semCotacao();
        MercadoFalso valido = new MercadoFalso("Beta").preco(LEI, "2.00");
        SistemaCompras sistema = criarSistema(invalido, valido);
        Logger logger = Logger.getLogger(SistemaCompras.class.getName());
        List<LogRecord> registros = new ArrayList<>();
        Handler handler = new Handler() {
            @Override
            public void publish(LogRecord record) {
                registros.add(record);
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };
        logger.addHandler(handler);

        try {
            sistema.receberLista("ana", Map.of(LEI, 1));
            sistema.fecharRodada();
        } finally {
            logger.removeHandler(handler);
        }

        assertEquals(1, registros.size());
        assertEquals(Level.WARNING, registros.get(0).getLevel());
        assertFalse(registros.get(0).getMessage().contains("Nome"));
        assertFalse(registros.get(0).getMessage().contains("\n"));
    }

    @Test
    public void escolha_empateEscolheNomeAlfabeticamenteMenor() {
        MercadoFalso beta = new MercadoFalso("Beta").preco(LEI, "2.00");
        MercadoFalso alfa = new MercadoFalso("Alfa").preco(LEI, "2.00");
        SistemaCompras sistema = criarSistema(beta, alfa);

        sistema.receberLista("ana", Map.of(LEI, 1));
        ResultadoRodada resultado = sistema.fecharRodada();

        assertEquals("Alfa", resultado.getMercadoVencedor());
    }

    @Test
    public void escolha_descartaCotacaoQueNaoTemTodosOsSkus() {
        MercadoFalso incompleto = new MercadoFalso("Alfa").preco(LEI, "1.00"); // falta ARR
        MercadoFalso completo = new MercadoFalso("Beta").preco(LEI, "1.00").preco(ARR, "1.00");
        SistemaCompras sistema = criarSistema(incompleto, completo);

        sistema.receberLista("ana", Map.of(LEI, 1, ARR, 1));
        ResultadoRodada resultado = sistema.fecharRodada();

        assertEquals("Beta", resultado.getMercadoVencedor());
    }

    @Test
    public void cotacao_ErrorPropaga() {
        MercadoFalso erroJvm = new MercadoFalso("Alfa")
                .preco(LEI, "1.00")
                .falhandoCom(new Error("falha da JVM"));
        SistemaCompras sistema = criarSistema(erroJvm);

        sistema.receberLista("ana", Map.of(LEI, 1));

        assertThrows(Error.class, sistema::fecharRodada);
    }

    @Test
    public void cotacao_ErrorNoFretePropaga() {
        MercadoFalso erroNoFrete = new MercadoFalso("Alfa")
                .preco(LEI, "1.00")
                .falhandoNoFrete(new AssertionError("falha grave no frete"));
        SistemaCompras sistema = criarSistema(erroNoFrete);

        sistema.receberLista("ana", Map.of(LEI, 1));

        assertThrows(AssertionError.class, sistema::fecharRodada);
        assertEquals(1, erroNoFrete.chamadasFrete);
    }

    @Test
    public void escolha_descartaMapaDePrecosNulo() {
        MercadoFalso semCotacao = new MercadoFalso("Alfa").semCotacao();
        MercadoFalso valido = new MercadoFalso("Beta").preco(LEI, "2.00");
        SistemaCompras sistema = criarSistema(semCotacao, valido);

        sistema.receberLista("ana", Map.of(LEI, 1));
        ResultadoRodada resultado = sistema.fecharRodada();

        assertEquals("Beta", resultado.getMercadoVencedor());
    }

    @Test
    public void escolha_descartaPrecoNulo() {
        MercadoFalso invalido = new MercadoFalso("Alfa").precoNulo(LEI);
        MercadoFalso valido = new MercadoFalso("Beta").preco(LEI, "1.00");
        SistemaCompras sistema = criarSistema(invalido, valido);

        sistema.receberLista("ana", Map.of(LEI, 1));
        ResultadoRodada resultado = sistema.fecharRodada();

        assertEquals("Beta", resultado.getMercadoVencedor());
    }

    @Test
    public void escolha_descartaPrecoAbaixoDeUmCentavo() {
        MercadoFalso invalido = new MercadoFalso("Alfa").preco(LEI, "0.00");
        MercadoFalso valido = new MercadoFalso("Beta").preco(LEI, "1.00");
        SistemaCompras sistema = criarSistema(invalido, valido);

        sistema.receberLista("ana", Map.of(LEI, 1));
        ResultadoRodada resultado = sistema.fecharRodada();

        assertEquals("Beta", resultado.getMercadoVencedor());
    }

    @Test
    public void escolha_descartaFreteNulo() {
        MercadoFalso invalido = new MercadoFalso("Alfa").preco(LEI, "0.50").freteNulo();
        MercadoFalso valido = new MercadoFalso("Beta").preco(LEI, "1.00").frete("0.00");
        SistemaCompras sistema = criarSistema(invalido, valido);

        sistema.receberLista("ana", Map.of(LEI, 1));
        ResultadoRodada resultado = sistema.fecharRodada();

        assertEquals("Beta", resultado.getMercadoVencedor());
    }

    @Test
    public void escolha_descartaFreteNegativo() {
        MercadoFalso invalido = new MercadoFalso("Alfa").preco(LEI, "0.50").frete("-1.00");
        MercadoFalso valido = new MercadoFalso("Beta").preco(LEI, "1.00").frete("0.00");
        SistemaCompras sistema = criarSistema(invalido, valido);

        sistema.receberLista("ana", Map.of(LEI, 1));
        ResultadoRodada resultado = sistema.fecharRodada();

        assertEquals("Beta", resultado.getMercadoVencedor());
    }

    @Test
    public void escolha_descartaMercadoIndisponivelAoCalcularFrete() {
        MercadoFalso indisponivel = new MercadoFalso("Alfa")
                .preco(LEI, "0.50")
                .falhandoNoFrete(new MercadoIndisponivelException("frete indisponível"));
        MercadoFalso valido = new MercadoFalso("Gama").preco(LEI, "1.00").frete("0.00");
        SistemaCompras sistema = criarSistema(indisponivel, valido);

        sistema.receberLista("ana", Map.of(LEI, 1));
        ResultadoRodada resultado = sistema.fecharRodada();

        assertEquals("Gama", resultado.getMercadoVencedor());
    }

    @Test
    public void escolha_descartaRuntimeExceptionAoCalcularFrete() {
        MercadoFalso falha = new MercadoFalso("Alfa")
                .preco(LEI, "0.50")
                .falhandoNoFrete(new IllegalStateException("erro no frete"));
        MercadoFalso valido = new MercadoFalso("Gama").preco(LEI, "1.00").frete("0.00");
        SistemaCompras sistema = criarSistema(falha, valido);

        sistema.receberLista("ana", Map.of(LEI, 1));
        ResultadoRodada resultado = sistema.fecharRodada();

        assertEquals("Gama", resultado.getMercadoVencedor());
    }

    @Test
    public void escolha_descartaNomeNulo() {
        MercadoFalso invalido = new MercadoFalso(null).preco(LEI, "0.50");
        MercadoFalso valido = new MercadoFalso("Gama").preco(LEI, "1.00");
        SistemaCompras sistema = criarSistema(invalido, valido);

        sistema.receberLista("ana", Map.of(LEI, 1));
        ResultadoRodada resultado = sistema.fecharRodada();

        assertEquals("Gama", resultado.getMercadoVencedor());
    }

    @Test
    public void escolha_descartaNomeEmBranco() {
        MercadoFalso invalido = new MercadoFalso(" \t").preco(LEI, "0.50");
        MercadoFalso valido = new MercadoFalso("Gama").preco(LEI, "1.00");
        SistemaCompras sistema = criarSistema(invalido, valido);

        sistema.receberLista("ana", Map.of(LEI, 1));
        ResultadoRodada resultado = sistema.fecharRodada();

        assertEquals("Gama", resultado.getMercadoVencedor());
    }

    @Test
    public void escolha_arredondaCadaSkuAntesDeSomar() {
        MercadoFalso alfa = new MercadoFalso("Alfa")
                .preco(LEI, "0.014").preco(ARR, "0.014").frete("0.00");
        MercadoFalso beta = new MercadoFalso("Beta")
                .preco(LEI, "0.015").preco(ARR, "0.010").frete("0.00");
        SistemaCompras sistema = criarSistema(beta, alfa);

        sistema.receberLista("ana", Map.of(LEI, 1, ARR, 1));
        ResultadoRodada resultado = sistema.fecharRodada();

        assertEquals("Alfa", resultado.getMercadoVencedor());
    }

    @Test
    public void escolha_arredondaPrecoComHalfEvenSemEmpate() {
        MercadoFalso alfa = new MercadoFalso("Alfa")
                .preco(LEI, "0.010").preco(ARR, "0.010").preco(FEI, "0.040");
        MercadoFalso zeta = new MercadoFalso("Zeta")
                .preco(LEI, "0.025").preco(ARR, "0.025").preco(FEI, "0.010");
        SistemaCompras sistema = criarSistema(alfa, zeta);

        sistema.receberLista("ana", Map.of(LEI, 1, ARR, 1, FEI, 1));
        ResultadoRodada resultado = sistema.fecharRodada();

        assertEquals("Zeta", resultado.getMercadoVencedor());
    }

    @Test
    public void escolha_arredondaFreteComHalfEven() {
        MercadoFalso alfa = new MercadoFalso("Alfa").preco(LEI, "1.00").frete("0.045");
        SistemaCompras sistema = criarSistema(alfa);

        sistema.receberLista("ana", Map.of(LEI, 1));
        ResultadoRodada resultado = sistema.fecharRodada();

        assertEquals(new BigDecimal("1.04"), resultado.getTotalLote());
    }

    @Test
    public void escolha_ignoraSkusExtrasNaCotacao() {
        MercadoFalso alfa = new MercadoFalso("Alfa")
                .preco(LEI, "1.00").preco("SKU-EXTRA", "0.01");
        MercadoFalso beta = new MercadoFalso("Beta").preco(LEI, "2.00");
        SistemaCompras sistema = criarSistema(alfa, beta);

        sistema.receberLista("ana", Map.of(LEI, 1));
        ResultadoRodada resultado = sistema.fecharRodada();

        assertEquals("Alfa", resultado.getMercadoVencedor());
    }

}