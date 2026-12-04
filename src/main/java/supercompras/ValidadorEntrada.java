package supercompras;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.logging.Logger;
import java.util.regex.Pattern;

/** Barricada da entrada (RN-01, RN-02): depois dela, o sistema confia nos dados. */
final class ValidadorEntrada {

    private static final Logger LOG = Logger.getLogger(ValidadorEntrada.class.getName());
    private static final Pattern FORMATO_COMPRADOR = Pattern.compile("[a-z0-9][a-z0-9_.-]{2,29}");
    private static final Pattern FORMATO_SKU = Pattern.compile("[A-Z]{3}-[0-9]{4}");
    private static final int MIN_ITENS = 1;
    private static final int MAX_ITENS = 20;
    private static final int MIN_QUANTIDADE = 1;
    private static final int MAX_QUANTIDADE = 999;

    private ValidadorEntrada() {
    }

    static void validarComprador(String compradorId) {
        if (compradorId == null || !FORMATO_COMPRADOR.matcher(compradorId).matches()) {
            throw rejeicao("identificador de comprador fora do formato");
        }
    }

    /** Devolve uma cópia imutável e já validada da lista. */
    static Map<String, Integer> validarLista(Map<String, Integer> itens) {
        Map<String, Integer> copia = copiar(itens);
        if (copia.size() < MIN_ITENS || copia.size() > MAX_ITENS) {
            throw rejeicao("a lista deve ter de 1 a 20 itens");
        }
        for (Map.Entry<String, Integer> item : copia.entrySet()) {
            if (item.getKey() == null || !FORMATO_SKU.matcher(item.getKey()).matches()) {
                throw rejeicao("SKU fora do formato");
            }
            Integer quantidade = item.getValue();
            if (quantidade == null || quantidade < MIN_QUANTIDADE || quantidade > MAX_QUANTIDADE) {
                throw rejeicao("quantidade fora da faixa de 1 a 999");
            }
        }
        return Collections.unmodifiableMap(copia);
    }

    /** Lê o mapa do chamador uma única vez; daqui em diante só a cópia é usada. */
    private static Map<String, Integer> copiar(Map<String, Integer> itens) {
        if (itens == null) {
            throw rejeicao("lista nula");
        }
        try {
            return new HashMap<>(itens);
        } catch (RuntimeException e) {
            throw rejeicao("lista ilegível");
        }
    }

    /** Registra a rejeição sem o valor recebido e devolve a exceção para o chamador lançar. */
    static EntradaInvalidaException rejeicao(String motivo) {
        LOG.warning("Lista rejeitada: " + motivo);
        return new EntradaInvalidaException("Lista rejeitada: " + motivo);
    }
}
