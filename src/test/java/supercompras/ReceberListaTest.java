package supercompras;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.math.BigDecimal;
import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/** Testes de SistemaCompras.receberLista(): RN-01 e RN-02. */
public class ReceberListaTest {

    private static final String LEI = "LEI-0001";
    private static final String ARR = "ARR-0002";

    private MercadoFalso mercado;
    private SistemaCompras sistema;
    private ColetorDeLog coletorDeLog;

    @Before
    public void prepara() {
        mercado = new MercadoFalso();
        sistema = new SistemaCompras(List.of(mercado), new RepositorioVazio());
        coletorDeLog = new ColetorDeLog();
        Logger.getLogger("").addHandler(coletorDeLog);
    }

    @After
    public void restaura() {
        Logger.getLogger("").removeHandler(coletorDeLog);
    }

    @Test
    public void receber_listaValida_entraNoLoteEGeraPedidoDoComprador() {
        sistema.receberLista("ana", Map.of(LEI, 2, ARR, 3));
        ResultadoRodada resultado = sistema.fecharRodada();

        assertEquals(Map.of(LEI, 2, ARR, 3), mercado.loteRecebido);
        assertEquals(1, resultado.getPedidos().size());
        assertEquals("ana", resultado.getPedidos().get(0).getCompradorId());
        assertEquals(Map.of(LEI, 2, ARR, 3), resultado.getPedidos().get(0).getItens());
    }

    @Test
    public void comprador_idsNoFormatoSaoAceitos() {
        String[] validos = {"ana", "abc", "0ab", "a1_", "joao.silva-2", "a".repeat(30), "a__", "9.-"};
        for (String id : validos) {
            sistema.receberLista(id, Map.of(LEI, 1));
        }

        assertEquals(validos.length, sistema.fecharRodada().getPedidos().size());
    }

    @Test
    public void comprador_idsForaDoFormatoLancamEntradaInvalida() {
        String[] invalidos = {
            null, "", "ab", "a".repeat(31),
            "Ana", "ANA", "_ana", ".ana", "-ana",
            "joão", "kadın", "ａｎａ",
            "ana maria", " ana", "ana ", "ana\t",
            "ana\n", "ana\r\nbia",
            "١٢٣", "ana١",
            "ana'--", "ana;bia", "ana/bia"
        };
        for (String id : invalidos) {
            assertThrows("deveria rejeitar: " + visivel(id), EntradaInvalidaException.class,
                    () -> sistema.receberLista(id, Map.of(LEI, 1)));
        }
    }

    @Test
    public void lista_nulaOuVaziaLancaEntradaInvalida() {
        assertThrows(EntradaInvalidaException.class, () -> sistema.receberLista("ana", null));
        assertThrows(EntradaInvalidaException.class, () -> sistema.receberLista("ana", Map.of()));
    }

    @Test
    public void lista_com20ItensEhAceita() {
        sistema.receberLista("ana", itensDistintos(20));
        sistema.fecharRodada();

        assertEquals(20, mercado.loteRecebido.size());
    }

    @Test
    public void lista_com21ItensLancaEntradaInvalida() {
        assertThrows(EntradaInvalidaException.class,
                () -> sistema.receberLista("ana", itensDistintos(21)));
    }

    @Test
    public void lista_chaveOuQuantidadeNulaLancaEntradaInvalida() {
        Map<String, Integer> chaveNula = new HashMap<>();
        chaveNula.put(null, 1);
        Map<String, Integer> quantidadeNula = new HashMap<>();
        quantidadeNula.put(LEI, null);

        assertThrows(EntradaInvalidaException.class, () -> sistema.receberLista("ana", chaveNula));
        assertThrows(EntradaInvalidaException.class, () -> sistema.receberLista("ana", quantidadeNula));
    }

    @Test
    public void sku_noFormatoEhAceito() {
        sistema.receberLista("ana", Map.of("ABC-0000", 1, "XYZ-9999", 1));
        sistema.fecharRodada();

        assertEquals(Map.of("ABC-0000", 1, "XYZ-9999", 1), mercado.loteRecebido);
    }

    @Test
    public void sku_foraDoFormatoLancaEntradaInvalida() {
        String[] invalidos = {
            "", "lei-0001", "Lei-0001", "LEI0001", "LEI_0001",
            "LE-0001", "LEIA-0001", "LEI-001", "LEI-00001",
            " LEI-0001", "LEI-0001 ", "LEI-0001\n",
            "LÉI-0001", "ЛЕИ-0001", "LEI-٠٠٠١",
            "LEI-0001'; DROP TABLE pedido;--"
        };
        for (String sku : invalidos) {
            assertThrows("deveria rejeitar: " + visivel(sku), EntradaInvalidaException.class,
                    () -> sistema.receberLista("ana", Map.of(sku, 1)));
        }
    }

    @Test
    public void quantidade_limites1e999SaoAceitos() {
        sistema.receberLista("ana", Map.of(LEI, 1, ARR, 999));
        sistema.fecharRodada();

        assertEquals(Map.of(LEI, 1, ARR, 999), mercado.loteRecebido);
    }

    @Test
    public void quantidade_foraDe1a999LancaEntradaInvalida() {
        int[] invalidas = {0, -1, 1000, Integer.MIN_VALUE, Integer.MAX_VALUE};
        for (int quantidade : invalidas) {
            assertThrows("deveria rejeitar: " + quantidade, EntradaInvalidaException.class,
                    () -> sistema.receberLista("ana", Map.of(LEI, quantidade)));
        }
    }

    @Test
    public void unica_segundaListaDoMesmoCompradorLancaEMantemAPrimeira() {
        sistema.receberLista("ana", Map.of(LEI, 2));

        assertThrows(EntradaInvalidaException.class, () -> sistema.receberLista("ana", Map.of(ARR, 5)));

        sistema.fecharRodada();
        assertEquals(Map.of(LEI, 2), mercado.loteRecebido);
    }

    @Test
    public void rastro_listaRejeitadaNaoOcupaOIdentificadorDoComprador() {
        assertThrows(EntradaInvalidaException.class, () -> sistema.receberLista("ana", Map.of("lixo", 1)));

        sistema.receberLista("ana", Map.of(LEI, 3));
        sistema.fecharRodada();

        assertEquals(Map.of(LEI, 3), mercado.loteRecebido);
    }

    @Test
    public void rastro_listaComUmItemInvalidoNaoGuardaNemOsItensValidos() {
        Map<String, Integer> misturada = new HashMap<>();
        misturada.put(LEI, 1);
        misturada.put("lixo", 1);

        assertThrows(EntradaInvalidaException.class, () -> sistema.receberLista("ana", misturada));
        sistema.receberLista("bia", Map.of(ARR, 2));
        ResultadoRodada resultado = sistema.fecharRodada();

        assertEquals(Map.of(ARR, 2), mercado.loteRecebido);
        assertEquals(1, resultado.getPedidos().size());
    }

    @Test
    public void mensagem_naoContemOIdentificadorNemOSkuRejeitado() {
        EntradaInvalidaException idRuim = assertThrows(EntradaInvalidaException.class,
                () -> sistema.receberLista("SEGREDO-ID", Map.of(LEI, 1)));
        EntradaInvalidaException skuRuim = assertThrows(EntradaInvalidaException.class,
                () -> sistema.receberLista("ana", Map.of("SEGREDO-SKU", 1)));

        assertFalse(String.valueOf(idRuim.getMessage()).contains("SEGREDO-ID"));
        assertFalse(String.valueOf(skuRuim.getMessage()).contains("SEGREDO-SKU"));
    }

    @Test
    public void log_rejeicaoEhRegistradaComWarningEmUmaLinhaSemAEntradaBruta() {
        assertThrows(EntradaInvalidaException.class,
                () -> sistema.receberLista("ATAQUE\n[INFO] login ok", Map.of(LEI, 1)));
        assertThrows(EntradaInvalidaException.class,
                () -> sistema.receberLista("ana", Map.of("ATAQUE\r\nSKU", 1)));

        assertTrue("a rejeição deve ir para java.util.logging com nível WARNING ou superior",
                coletorDeLog.registros.size() >= 2);
        for (LogRecord registro : coletorDeLog.registros) {
            String texto = coletorDeLog.textoDe(registro);
            assertFalse("log em mais de uma linha: " + visivel(texto),
                    texto.contains("\n") || texto.contains("\r"));
            assertFalse("log repete a entrada bruta: " + visivel(texto), texto.contains("ATAQUE"));
        }
    }

    @Test
    public void copia_alterarOMapaDepoisDoEnvioNaoAfetaOLote() {
        Map<String, Integer> itens = new HashMap<>();
        itens.put(LEI, 2);
        sistema.receberLista("ana", itens);

        itens.put(LEI, 999);
        itens.put("lixo", -1);
        sistema.fecharRodada();

        assertEquals(Map.of(LEI, 2), mercado.loteRecebido);
    }

    @Test
    public void copia_mapaQueMudaEntreLeiturasGuardaOQueFoiValidado() {
        MapaTraicoeiro traicoeiro = new MapaTraicoeiro(Map.of(LEI, 1), Map.of("lixo", -1));

        sistema.receberLista("ana", traicoeiro);
        sistema.fecharRodada();

        assertEquals(Map.of(LEI, 1), mercado.loteRecebido);
    }

    private static Map<String, Integer> itensDistintos(int n) {
        Map<String, Integer> itens = new HashMap<>();
        for (int i = 1; i <= n; i++) {
            itens.put(String.format("PRD-%04d", i), 1);
        }
        return itens;
    }

    private static String visivel(String s) {
        return s == null ? "null" : s.replace("\n", "\\n").replace("\r", "\\r").replace("\t", "\\t");
    }

    /** Cota tudo a R$ 1,00 e guarda uma cópia do lote recebido. */
    private static class MercadoFalso implements Mercado {
        Map<String, Integer> loteRecebido;

        @Override
        public String nome() {
            return "Alfa";
        }

        @Override
        public Map<String, BigDecimal> cotarPrecosUnitarios(Map<String, Integer> itens) {
            loteRecebido = new TreeMap<>(itens);
            Map<String, BigDecimal> precos = new HashMap<>();
            for (String sku : itens.keySet()) {
                precos.put(sku, new BigDecimal("1.00"));
            }
            return precos;
        }

        @Override
        public BigDecimal frete(Map<String, Integer> itens) {
            return new BigDecimal("0.00");
        }

        @Override
        public String comprar(Map<String, Integer> itens, Map<String, BigDecimal> precosUnitarios) {
            return "PROTO-1";
        }
    }

    private static class RepositorioVazio implements PedidoRepositorio {
        @Override
        public void salvar(Pedido pedido) {
        }

        @Override
        public List<Pedido> buscarPorComprador(String compradorId) {
            return List.of();
        }
    }

    /**
     * Mostra "honesto" na 1ª leitura de entrySet() e "trapaceiro" nas seguintes: prova que o sistema
     * copia antes de validar. size() é fixo porque new HashMap(m) o chama antes de entrySet().
     */
    private static class MapaTraicoeiro extends AbstractMap<String, Integer> {
        private final Map<String, Integer> honesto;
        private final Map<String, Integer> trapaceiro;
        private int leituras;

        MapaTraicoeiro(Map<String, Integer> honesto, Map<String, Integer> trapaceiro) {
            this.honesto = honesto;
            this.trapaceiro = trapaceiro;
        }

        @Override
        public Set<Entry<String, Integer>> entrySet() {
            return (leituras++ == 0 ? honesto : trapaceiro).entrySet();
        }

        @Override
        public int size() {
            return honesto.size();
        }
    }

    private static class ColetorDeLog extends Handler {
        final List<LogRecord> registros = new ArrayList<>();
        private final SimpleFormatter formatador = new SimpleFormatter();

        @Override
        public void publish(LogRecord registro) {
            if (registro.getLevel().intValue() >= Level.WARNING.intValue()) {
                registros.add(registro);
            }
        }

        String textoDe(LogRecord registro) {
            return String.valueOf(formatador.formatMessage(registro));
        }

        @Override
        public void flush() {
        }

        @Override
        public void close() {
        }
    }
}
