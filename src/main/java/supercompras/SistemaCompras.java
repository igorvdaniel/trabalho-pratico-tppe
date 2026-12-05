package supercompras;

import java.math.BigDecimal;
import java.util.*;
import java.util.logging.Logger;
import java.math.RoundingMode;

/**
 * Compras coletivas de supermercado.
 * (código legado: funciona "na maioria dos casos")
 */
public class SistemaCompras {
    private static final Logger LOGGER = Logger.getLogger(SistemaCompras.class.getName());
    private static final BigDecimal PRECO_MINIMO = new BigDecimal("0.01");

    public List<Mercado> mercados;
    public PedidoRepositorio repo;
    public Map<String, Map<String, Integer>> listas = new LinkedHashMap<>();
    static int contador = 0;

    public SistemaCompras(List<Mercado> mercados, PedidoRepositorio repo) {
        this.mercados = mercados;
        this.repo = repo;
    }

    public void receberLista(String compradorId, Map<String, Integer> itens) {
        ValidadorEntrada.validarComprador(compradorId);
        Map<String, Integer> lista = ValidadorEntrada.validarLista(itens);
        if (listas.containsKey(compradorId)) {
            throw ValidadorEntrada.rejeicao("o comprador já enviou uma lista nesta rodada");
        }
        listas.put(compradorId, lista);
    }

    private record SelecaoMercado(
            Mercado mercado,
            Map<String, BigDecimal> precos,
            BigDecimal frete,
            String nome) {
    }

    private Map<String, Integer> montarLote() {
        Map<String, Integer> lote = new TreeMap<>();
        for (String c : listas.keySet()) {
            Map<String, Integer> l = listas.get(c);
            for (String sku : l.keySet()) {
                if (lote.containsKey(sku)) {
                    lote.put(sku, lote.get(sku) + l.get(sku));
                } else {
                    lote.put(sku, l.get(sku));
                }
            }
        }
        return Collections.unmodifiableMap(lote);
    }

    private SelecaoMercado cotarESelecionarMercado(Map<String, Integer> loteImutavel) {
        Mercado vencedor = null;
        BigDecimal melhorTotal = null;
        Map<String, BigDecimal> melhorPrecos = null;
        BigDecimal melhorFrete = null;
        String nomeVencedor = null;

        for (Mercado m : mercados) {
            Map<String, BigDecimal> precosRecebidos = null;
            boolean chamadaCotacaoFalhou = false;
            try {
                precosRecebidos = m.cotarPrecosUnitarios(loteImutavel);
            } catch (MercadoIndisponivelException | RuntimeException e) {
                chamadaCotacaoFalhou = true;
            }

            Map<String, BigDecimal> precosCopiados = new TreeMap<>();
            boolean precosValidos = !chamadaCotacaoFalhou && precosRecebidos != null;
            if (precosValidos) {
                try {
                    for (String sku : loteImutavel.keySet()) {
                        BigDecimal preco = precosRecebidos.get(sku);
                        if (preco == null || preco.compareTo(PRECO_MINIMO) < 0) {
                            precosValidos = false;
                            break;
                        }
                        precosCopiados.put(sku, preco);
                    }
                } catch (RuntimeException e) {
                    precosValidos = false;
                }
            }

            BigDecimal frete = null;
            boolean chamadaFreteFalhou = false;
            try {
                frete = m.frete(loteImutavel);
            } catch (MercadoIndisponivelException | RuntimeException e) {
                chamadaFreteFalhou = true;
            }

            String nome = null;
            boolean nomeValido = true;
            try {
                nome = m.nome();
            } catch (RuntimeException e) {
                nomeValido = false;
            }

            if (chamadaCotacaoFalhou || chamadaFreteFalhou || !precosValidos
                    || frete == null || frete.signum() < 0
                    || !nomeValido || nome == null || nome.isBlank()) {
                registrarCotacaoInvalida();
                continue;
            }

            BigDecimal somaItens = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_EVEN);
            for (String sku : loteImutavel.keySet()) {
                BigDecimal quantidade = BigDecimal.valueOf(loteImutavel.get(sku));
                BigDecimal valorSku = precosCopiados.get(sku)
                        .multiply(quantidade)
                        .setScale(2, RoundingMode.HALF_EVEN);
                somaItens = somaItens.add(valorSku);
            }
            BigDecimal freteArredondado = frete.setScale(2, RoundingMode.HALF_EVEN);
            BigDecimal total = somaItens.add(freteArredondado);

            int comparacaoTotal = melhorTotal == null ? -1 : total.compareTo(melhorTotal);
            if (comparacaoTotal < 0
                    || (comparacaoTotal == 0 && nome.compareTo(nomeVencedor) < 0)) {
                melhorTotal = total;
                vencedor = m;
                melhorPrecos = precosCopiados;
                melhorFrete = freteArredondado;
                nomeVencedor = nome;
            }
        }

        return new SelecaoMercado(vencedor, melhorPrecos, melhorFrete, nomeVencedor);
    }

    // fecha a rodada: cota, compra e divide
    public ResultadoRodada fecharRodada() {
        contador++;
        Map<String, Integer> loteImutavel = montarLote();
        SelecaoMercado selecao = cotarESelecionarMercado(loteImutavel);
        Mercado vencedor = selecao.mercado();
        Map<String, BigDecimal> melhorPrecos = selecao.precos();
        BigDecimal melhorFrete = selecao.frete();
        String nomeVencedor = selecao.nome();

        // compra
        String protocolo = null;
        try {
            protocolo = vencedor.comprar(loteImutavel, melhorPrecos);
        } catch (Exception e) {
            e.printStackTrace();
        }
        ResultadoRodada r = new ResultadoRodada();
        r.mercadoVencedor = nomeVencedor;
        r.protocolo = protocolo;
        BigDecimal freteLote = melhorFrete;
        double totalLote = 0;
        // divide entre os compradores
        for (String c : listas.keySet()) {
            Map<String, Integer> l = listas.get(c);
            Pedido p = new Pedido();
            p.setId(protocolo + "-" + c);
            p.setCompradorId(c);
            p.setMercado(nomeVencedor);
            p.setProtocolo(protocolo);
            p.setItens(l);
            double sub = 0;
            Map<String, BigDecimal> valores = new HashMap<>();
            for (String sku : l.keySet()) {
                double v = melhorPrecos.get(sku).doubleValue() * l.get(sku);
                v = Math.round(v * 100) / 100.0;
                valores.put(sku, BigDecimal.valueOf(v));
                sub += v;
            }
            p.setValoresPorSku(valores);
            p.setSubtotal(BigDecimal.valueOf(sub));
            double f = freteLote.doubleValue() / listas.size();
            p.setFrete(BigDecimal.valueOf(Math.round(f * 100) / 100.0));
            p.setTotal(BigDecimal.valueOf(Math.round((sub + f) * 100) / 100.0));
            totalLote += sub + f;
            r.pedidos.add(p);
            repo.salvar(p);
        }
        r.totalLote = BigDecimal.valueOf(Math.round(totalLote * 100) / 100.0);
        listas.clear();
        return r;
    }

    private static void registrarCotacaoInvalida() {
        LOGGER.warning("Cotação de mercado descartada");
    }
}
