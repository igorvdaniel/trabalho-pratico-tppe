package supercompras;

import java.math.BigDecimal;
import java.math.BigInteger;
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
            String nome,
            BigDecimal total) {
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

    private List<SelecaoMercado> cotarESelecionarMercado(Map<String, Integer> loteImutavel) {
        List<SelecaoMercado> cotacoes = new ArrayList<>();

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

            cotacoes.add(new SelecaoMercado(m, Map.copyOf(precosCopiados),
                    freteArredondado, nome, total));
        }

        cotacoes.sort(Comparator.comparing(SelecaoMercado::total)
                .thenComparing(SelecaoMercado::nome));
        return cotacoes;
    }

    private record CompraRealizada(SelecaoMercado cotacao, String protocolo) {
    }

    private CompraRealizada realizarCompra(Map<String, Integer> loteImutavel,
                                           List<SelecaoMercado> cotacoes) {
        if (cotacoes.isEmpty()) {
            throw new SemCotacaoValidaException("Nenhuma cotação válida");
        }

        Set<Mercado> mercadosTentados = Collections.newSetFromMap(new IdentityHashMap<>());
        for (SelecaoMercado cotacao : cotacoes) {
            if (!mercadosTentados.add(cotacao.mercado())) {
                continue;
            }
            try {
                String protocolo = cotacao.mercado().comprar(loteImutavel, cotacao.precos());
                if (protocolo != null && !protocolo.isBlank()) {
                    return new CompraRealizada(cotacao, protocolo);
                }
            } catch (MercadoIndisponivelException | RuntimeException e) {
                // A falha de compra permite tentar a próxima cotação válida.
            }
        }
        throw new CompraNaoRealizadaException("Nenhum mercado aceitou a compra");
    }

    
    private static Map<String, BigInteger> repartirCentavos(
            BigInteger total, Map<String, BigInteger> pesos) {
        BigInteger somaPesos = pesos.values().stream()
                .reduce(BigInteger.ZERO, BigInteger::add);
        Map<String, BigInteger> parcelas = new TreeMap<>();
        Map<String, BigInteger> restos = new HashMap<>();
        BigInteger distribuido = BigInteger.ZERO;

        for (String comprador : pesos.keySet()) {
            BigInteger[] divisao = total.multiply(pesos.get(comprador))
                    .divideAndRemainder(somaPesos);
            parcelas.put(comprador, divisao[0]);
            restos.put(comprador, divisao[1]);
            distribuido = distribuido.add(divisao[0]);
        }

        List<String> ordem = new ArrayList<>(pesos.keySet());
        ordem.sort(Comparator.<String, BigInteger>comparing(restos::get)
                .reversed().thenComparing(Comparator.naturalOrder()));

        int faltantes = total.subtract(distribuido).intValueExact();
        assert faltantes >= 0 && faltantes <= ordem.size();
        for (int i = 0; i < faltantes; i++) {
            String comprador = ordem.get(i);
            parcelas.put(comprador, parcelas.get(comprador).add(BigInteger.ONE));
        }
        return parcelas;
    }

    public ResultadoRodada fecharRodada() {
        if (listas.isEmpty()) {
            throw new IllegalStateException("Nenhuma lista pendente");
        }
        contador++;
        Map<String, Integer> loteImutavel = montarLote();
        List<SelecaoMercado> cotacoes = cotarESelecionarMercado(loteImutavel);
        CompraRealizada compra = realizarCompra(loteImutavel, cotacoes);
    
        Map<String, Map<String, Integer>> listasDaRodada = new TreeMap<>(listas);
        listas.clear();
        SelecaoMercado vencedora = compra.cotacao();
        String protocolo = compra.protocolo();
        String nomeVencedor = vencedora.nome();

        ResultadoRodada r = new ResultadoRodada();
        r.mercadoVencedor = nomeVencedor;
        r.protocolo = protocolo;
        r.totalLote = vencedora.total();

        Map<String, Map<String, BigDecimal>> valoresPorComprador = new TreeMap<>();
        for (String comprador : listasDaRodada.keySet()) {
            valoresPorComprador.put(comprador, new TreeMap<>());
        }

        for (String sku : loteImutavel.keySet()) {
            BigDecimal valorLinha = vencedora.precos().get(sku)
                    .multiply(BigDecimal.valueOf(loteImutavel.get(sku)))
                    .setScale(2, RoundingMode.HALF_EVEN);
            Map<String, BigInteger> pesos = new TreeMap<>();
            for (String comprador : valoresPorComprador.keySet()) {
                Integer quantidade = listasDaRodada.get(comprador).get(sku);
                if (quantidade != null) {
                    pesos.put(comprador, BigInteger.valueOf(quantidade));
                }
            }
            Map<String, BigInteger> parcelas = repartirCentavos(
                    valorLinha.unscaledValue(), pesos);
            for (String comprador : parcelas.keySet()) {
                valoresPorComprador.get(comprador).put(sku,
                        new BigDecimal(parcelas.get(comprador), 2));
            }
        }

        Map<String, BigInteger> subtotais = new TreeMap<>();
        for (String comprador : valoresPorComprador.keySet()) {
            BigDecimal subtotal = valoresPorComprador.get(comprador).values().stream()
                    .reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add);
            subtotais.put(comprador, subtotal.unscaledValue());
        }
        Map<String, BigInteger> fretes = repartirCentavos(
                vencedora.frete().unscaledValue(), subtotais);

        BigDecimal totalPedidos = BigDecimal.ZERO.setScale(2);
        for (String comprador : valoresPorComprador.keySet()) {
            Pedido p = new Pedido();
            p.setId(protocolo + "-" + comprador);
            p.setCompradorId(comprador);
            p.setMercado(nomeVencedor);
            p.setProtocolo(protocolo);
            p.setItens(listasDaRodada.get(comprador));
            p.setValoresPorSku(valoresPorComprador.get(comprador));
            BigDecimal subtotal = new BigDecimal(subtotais.get(comprador), 2);
            BigDecimal frete = new BigDecimal(fretes.get(comprador), 2);
            p.setSubtotal(subtotal);
            p.setFrete(frete);
            p.setTotal(subtotal.add(frete));
            totalPedidos = totalPedidos.add(p.getTotal());
            r.pedidos.add(p);
        }
        assert totalPedidos.equals(r.totalLote) : "Total dos pedidos diverge do lote";
        PersistenciaException falhaPersistencia = null;
        for (Pedido pedido : r.pedidos) {
            try {
                repo.salvar(pedido);
            } catch (RuntimeException e) {
                if (falhaPersistencia == null) {
                    falhaPersistencia = new PersistenciaException(
                            "Falha ao persistir pedidos da compra " + protocolo
                                    + " no mercado " + nomeVencedor, e);
                } else {
                    falhaPersistencia.addSuppressed(e);
                }
            }
        }
        if (falhaPersistencia != null) {
            throw falhaPersistencia;
        }
        return r;
    }

    private static void registrarCotacaoInvalida() {
        LOGGER.warning("Cotação de mercado descartada");
    }
}
