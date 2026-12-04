package supercompras;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Repositório de pedidos em JDBC.
 *
 * Não é dono da conexão: nunca a fecha. Todo SQL é parametrizado, todo recurso é fechado com
 * try-with-resources e toda SQLException vira PersistenciaException (RN-11, RN-12).
 */
public class PedidoRepositorioJdbc implements PedidoRepositorio {

    // Textos vindos do mercado ficam em VARCHAR sem tamanho: a especificação não limita o comprimento.
    private static final String CRIAR_PEDIDO = "CREATE TABLE IF NOT EXISTS pedido ("
            + "id VARCHAR PRIMARY KEY, comprador_id VARCHAR(100), mercado VARCHAR, "
            + "protocolo VARCHAR, subtotal DECIMAL(19,2), frete DECIMAL(19,2), total DECIMAL(19,2))";
    private static final String CRIAR_PEDIDO_ITEM = "CREATE TABLE IF NOT EXISTS pedido_item ("
            + "pedido_id VARCHAR, sku VARCHAR(20), quantidade INT, valor DECIMAL(19,2))";
    private static final String INSERIR_PEDIDO = "INSERT INTO pedido "
            + "(id, comprador_id, mercado, protocolo, subtotal, frete, total) VALUES (?, ?, ?, ?, ?, ?, ?)";
    private static final String INSERIR_ITEM = "INSERT INTO pedido_item "
            + "(pedido_id, sku, quantidade, valor) VALUES (?, ?, ?, ?)";
    private static final String BUSCAR_PEDIDOS = "SELECT id, comprador_id, mercado, protocolo, subtotal, frete, total "
            + "FROM pedido WHERE comprador_id = ? ORDER BY id";
    private static final String BUSCAR_ITENS = "SELECT sku, quantidade, valor FROM pedido_item WHERE pedido_id = ?";

    private final Connection conexao;

    public PedidoRepositorioJdbc(Connection conexao) {
        if (conexao == null) {
            throw new IllegalArgumentException("conexão obrigatória");
        }
        this.conexao = conexao;
        try (Statement s = conexao.createStatement()) {
            s.execute(CRIAR_PEDIDO);
            s.execute(CRIAR_PEDIDO_ITEM);
        } catch (SQLException e) {
            throw new PersistenciaException("Falha ao criar o esquema de pedidos", e);
        }
    }

    @Override
    public void salvar(Pedido pedido) {
        boolean autocommitOriginal;
        try {
            autocommitOriginal = conexao.getAutoCommit();
        } catch (SQLException e) {
            throw new PersistenciaException("Falha ao salvar pedido", e);
        }
        try {
            conexao.setAutoCommit(false);
            inserirPedido(pedido);
            inserirItens(pedido);
            conexao.commit();
        } catch (SQLException e) {
            desfazer(e);
            restaurarAutocommit(autocommitOriginal, e);
            throw new PersistenciaException("Falha ao salvar pedido", e);
        } catch (RuntimeException e) {
            desfazer(e);
            restaurarAutocommit(autocommitOriginal, e);
            throw e;
        }
        restaurarAutocommit(autocommitOriginal, null);
    }

    private void inserirPedido(Pedido pedido) throws SQLException {
        try (PreparedStatement ps = conexao.prepareStatement(INSERIR_PEDIDO)) {
            ps.setString(1, pedido.getId());
            ps.setString(2, pedido.getCompradorId());
            ps.setString(3, pedido.getMercado());
            ps.setString(4, pedido.getProtocolo());
            ps.setBigDecimal(5, pedido.getSubtotal());
            ps.setBigDecimal(6, pedido.getFrete());
            ps.setBigDecimal(7, pedido.getTotal());
            ps.executeUpdate();
        }
    }

    private void inserirItens(Pedido pedido) throws SQLException {
        try (PreparedStatement ps = conexao.prepareStatement(INSERIR_ITEM)) {
            for (Map.Entry<String, Integer> item : pedido.getItens().entrySet()) {
                ps.setString(1, pedido.getId());
                ps.setString(2, item.getKey());
                ps.setInt(3, item.getValue());
                ps.setBigDecimal(4, pedido.getValoresPorSku().get(item.getKey()));
                ps.executeUpdate();
            }
        }
    }

    /** Desfaz a transação; uma falha no rollback não esconde a falha original. */
    private void desfazer(Exception original) {
        try {
            conexao.rollback();
        } catch (SQLException e) {
            original.addSuppressed(e);
        }
    }

    /** Com uma falha original pendente, a falha da restauração fica suprimida nela. */
    private void restaurarAutocommit(boolean autocommitOriginal, Exception original) {
        try {
            conexao.setAutoCommit(autocommitOriginal);
        } catch (SQLException e) {
            if (original == null) {
                throw new PersistenciaException("Falha ao restaurar o autocommit da conexão", e);
            }
            original.addSuppressed(e);
        }
    }

    @Override
    public List<Pedido> buscarPorComprador(String compradorId) {
        List<Pedido> pedidos = new ArrayList<>();
        try (PreparedStatement ps = conexao.prepareStatement(BUSCAR_PEDIDOS)) {
            ps.setString(1, compradorId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    pedidos.add(lerPedido(rs));
                }
            }
            for (Pedido pedido : pedidos) {
                lerItens(pedido);
            }
        } catch (SQLException e) {
            throw new PersistenciaException("Falha ao buscar pedidos", e);
        }
        return Collections.unmodifiableList(pedidos);
    }

    private Pedido lerPedido(ResultSet rs) throws SQLException {
        Pedido pedido = new Pedido();
        pedido.setId(rs.getString("id"));
        pedido.setCompradorId(rs.getString("comprador_id"));
        pedido.setMercado(rs.getString("mercado"));
        pedido.setProtocolo(rs.getString("protocolo"));
        pedido.setSubtotal(rs.getBigDecimal("subtotal"));
        pedido.setFrete(rs.getBigDecimal("frete"));
        pedido.setTotal(rs.getBigDecimal("total"));
        return pedido;
    }

    private void lerItens(Pedido pedido) throws SQLException {
        Map<String, Integer> itens = new HashMap<>();
        Map<String, BigDecimal> valores = new HashMap<>();
        try (PreparedStatement ps = conexao.prepareStatement(BUSCAR_ITENS)) {
            ps.setString(1, pedido.getId());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    itens.put(rs.getString("sku"), rs.getInt("quantidade"));
                    valores.put(rs.getString("sku"), rs.getBigDecimal("valor"));
                }
            }
        }
        pedido.setItens(Collections.unmodifiableMap(itens));
        pedido.setValoresPorSku(Collections.unmodifiableMap(valores));
    }
}
