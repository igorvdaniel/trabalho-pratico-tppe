package supercompras;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.util.*;

/** Fraciona os valores dos produtos e do frete entre os compradores (RN-07 e RN-09). */
final class Fracionador {
    private Fracionador() { }

    static List<Pedido> fracionar(Map<String, Map<String, Integer>> listasDaRodada,
                                  Map<String, Integer> loteImutavel,
                                  Map<String, BigDecimal> precos,
                                  BigDecimal freteLote,
                                  String nomeVencedor,
                                  String protocolo,
                                  BigDecimal totalLote) {
        List<Pedido> pedidos = new ArrayList<>();
        
        Map<String, Map<String, BigDecimal>> valoresPorComprador = new TreeMap<>();
        for (String comprador : listasDaRodada.keySet()) {
            valoresPorComprador.put(comprador, new TreeMap<>());
        }

        for (String sku : loteImutavel.keySet()) {
            BigDecimal valorLinha = precos.get(sku)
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
                freteLote.unscaledValue(), subtotais);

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
            pedidos.add(p);
        }
        assert totalPedidos.equals(totalLote) : "Total dos pedidos diverge do lote";
        return pedidos;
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

}
