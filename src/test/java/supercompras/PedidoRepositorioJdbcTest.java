package supercompras;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.sql.CallableStatement;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Testes do repositório JDBC contra um H2 em memória real (um banco novo por teste).
 *
 * Os testes de "caminho feliz" caracterizam o que o legado já faz. Os testes de RN-11 e RN-12
 * (injeção, texto literal, transação, PersistenciaException, recursos fechados, imutabilidade)
 * descrevem a especificação e FALHAM no legado: são o passo vermelho do TDD.
 */
public class PedidoRepositorioJdbcTest {

    private Connection conexao;
    private PedidoRepositorioJdbc repo;

    @Before
    public void abrirBanco() throws SQLException {
        conexao = novaConexao();
        repo = new PedidoRepositorioJdbc(conexao);
    }

    @After
    public void fecharBanco() throws SQLException {
        conexao.close();
    }

    // ---------------------------------------------------------------- construtor

    @Test
    public void construtorCriaAsTabelasDePedidoEItens() throws SQLException {
        try (Statement s = conexao.createStatement()) {
            try (ResultSet rs = s.executeQuery("SELECT COUNT(*) FROM pedido")) {
                assertTrue(rs.next());
                assertEquals(0, rs.getInt(1));
            }
            try (ResultSet rs = s.executeQuery("SELECT COUNT(*) FROM pedido_item")) {
                assertTrue(rs.next());
                assertEquals(0, rs.getInt(1));
            }
        }
    }

    @Test
    public void construtorNaoApagaDadosQuandoEsquemaJaExiste() {
        repo.salvar(pedido("PROTO-1", "ana", "Mercado A"));

        PedidoRepositorioJdbc outro = new PedidoRepositorioJdbc(conexao);

        assertEquals(1, outro.buscarPorComprador("ana").size());
    }

    @Test
    public void construtorNaoFechaAConexao() throws SQLException {
        assertFalse(conexao.isClosed());
    }

    @Test
    public void construtorComConexaoFechadaLancaPersistenciaException() throws SQLException {
        Connection fechada = novaConexao();
        fechada.close();
        try {
            new PedidoRepositorioJdbc(fechada);
            fail("esperava PersistenciaException");
        } catch (PersistenciaException e) {
            assertTrue(e.getCause() instanceof SQLException);
        }
    }

    @Test
    public void construtorComConexaoNulaFalhaImediatamente() {
        try {
            new PedidoRepositorioJdbc(null);
            fail("esperava IllegalArgumentException");
        } catch (IllegalArgumentException e) {
            // esperado: pré-condição violada por quem chamou
        }
    }

    // ---------------------------------------------------------------- salvar

    @Test
    public void salvarEBuscarDevolvePedidoComTodosOsCampos() {
        repo.salvar(pedido("PROTO-1", "ana", "Mercado A"));

        List<Pedido> pedidos = repo.buscarPorComprador("ana");

        assertEquals(1, pedidos.size());
        Pedido p = pedidos.get(0);
        assertEquals("PROTO-1-ana", p.getId());
        assertEquals("ana", p.getCompradorId());
        assertEquals("Mercado A", p.getMercado());
        assertEquals("PROTO-1", p.getProtocolo());
        assertEquals(Map.of("LEI-0001", 2, "ARR-0002", 1), p.getItens());
        assertEquals(Map.of("LEI-0001", new BigDecimal("5.00"), "ARR-0002", new BigDecimal("3.50")),
                p.getValoresPorSku());
        // equals de BigDecimal compara a escala: confere também a escala 2 (RN-09)
        assertEquals(new BigDecimal("8.50"), p.getSubtotal());
        assertEquals(new BigDecimal("1.25"), p.getFrete());
        assertEquals(new BigDecimal("9.75"), p.getTotal());
    }

    @Test
    public void salvarGravaTextoLiteralmenteMesmoComAspasESql() {
        String mercadoHostil = "Mercado d'Oeste'; DROP TABLE pedido; --";
        String protocoloHostil = "P'1\";--";
        repo.salvar(pedido(protocoloHostil, "ana", mercadoHostil));

        List<Pedido> pedidos = repo.buscarPorComprador("ana");

        assertEquals(1, pedidos.size());
        assertEquals(mercadoHostil, pedidos.get(0).getMercado());
        assertEquals(protocoloHostil, pedidos.get(0).getProtocolo());
    }

    @Test
    public void salvarGravaTextoLongoSemCortarNemFalhar() {
        // mercado e protocolo vêm de sistema externo e a especificação não limita o tamanho deles
        String mercadoLongo = "M".repeat(5000);
        String protocoloLongo = "P".repeat(5000);
        repo.salvar(pedido(protocoloLongo, "ana", mercadoLongo));

        List<Pedido> pedidos = repo.buscarPorComprador("ana");

        assertEquals(1, pedidos.size());
        assertEquals(mercadoLongo, pedidos.get(0).getMercado());
        assertEquals(protocoloLongo, pedidos.get(0).getProtocolo());
        assertEquals(protocoloLongo + "-ana", pedidos.get(0).getId());
        assertEquals(Map.of("LEI-0001", 2, "ARR-0002", 1), pedidos.get(0).getItens());
    }

    @Test
    public void salvarNaoFechaAConexao() throws SQLException {
        repo.salvar(pedido("PROTO-1", "ana", "Mercado A"));

        assertFalse(conexao.isClosed());
    }

    @Test
    public void salvarMantemAutocommitLigadoQuandoEstavaLigado() throws SQLException {
        conexao.setAutoCommit(true);

        repo.salvar(pedido("PROTO-1", "ana", "Mercado A"));

        assertTrue(conexao.getAutoCommit());
    }

    @Test
    public void salvarMantemAutocommitDesligadoQuandoEstavaDesligado() throws SQLException {
        conexao.setAutoCommit(false);

        repo.salvar(pedido("PROTO-1", "ana", "Mercado A"));

        assertFalse(conexao.getAutoCommit());
    }

    @Test
    public void salvarIdDuplicadoLancaPersistenciaExceptionComSQLExceptionComoCausa() {
        repo.salvar(pedido("PROTO-1", "ana", "Mercado A"));
        try {
            repo.salvar(pedido("PROTO-1", "ana", "Mercado A"));
            fail("esperava PersistenciaException");
        } catch (PersistenciaException e) {
            assertTrue(e.getCause() instanceof SQLException);
        }
    }

    @Test
    public void salvarComFalhaNosItensNaoDeixaPedidoPelaMetade() {
        // a coluna sku tem 20 caracteres: o INSERT do pedido passa e o do item falha
        Pedido p = pedido("PROTO-1", "ana", "Mercado A");
        String skuGrande = "X".repeat(300);
        p.setItens(Map.of(skuGrande, 1));
        p.setValoresPorSku(Map.of(skuGrande, new BigDecimal("1.00")));
        try {
            repo.salvar(p);
            fail("esperava PersistenciaException");
        } catch (PersistenciaException e) {
            assertTrue(e.getCause() instanceof SQLException);
        }

        assertTrue("pedido e itens devem ser gravados na mesma transação",
                repo.buscarPorComprador("ana").isEmpty());
    }

    @Test
    public void salvarComFalhaRestauraAutocommitENaoFechaAConexao() throws SQLException {
        conexao.setAutoCommit(true);
        repo.salvar(pedido("PROTO-1", "ana", "Mercado A"));
        try {
            repo.salvar(pedido("PROTO-1", "ana", "Mercado A"));
            fail("esperava PersistenciaException");
        } catch (PersistenciaException e) {
            // esperado
        }

        assertTrue(conexao.getAutoCommit());
        assertFalse(conexao.isClosed());
    }

    @Test
    public void salvarComErroInesperadoDesfazPedidoERestauraAutocommit() throws SQLException {
        // quantidade nula: o INSERT do pedido passa e o do item falha com NullPointerException,
        // que não é SQLException; a transação também precisa ser desfeita nesse caminho
        Pedido p = pedido("PROTO-1", "ana", "Mercado A");
        Map<String, Integer> itens = new HashMap<>();
        itens.put("LEI-0001", null);
        p.setItens(itens);
        boolean falhou = false;
        try {
            repo.salvar(p);
        } catch (RuntimeException e) {
            falhou = true;
        }

        assertTrue("salvar deveria falhar", falhou);
        assertTrue("autocommit deve ser restaurado em qualquer falha", conexao.getAutoCommit());
        assertTrue("pedido não pode ficar pela metade", repo.buscarPorComprador("ana").isEmpty());
    }

    @Test
    public void salvarFechaTodosOsRecursosJdbc() throws SQLException {
        Rastreador rastreador = new Rastreador();
        PedidoRepositorioJdbc rastreado = new PedidoRepositorioJdbc(rastreador.envolver(conexao));

        rastreado.salvar(pedido("PROTO-1", "ana", "Mercado A"));

        rastreador.verificarTudoFechado();
    }

    @Test
    public void salvarComFalhaFechaTodosOsRecursosJdbc() throws SQLException {
        repo.salvar(pedido("PROTO-1", "ana", "Mercado A"));
        Rastreador rastreador = new Rastreador();
        PedidoRepositorioJdbc rastreado = new PedidoRepositorioJdbc(rastreador.envolver(conexao));
        try {
            rastreado.salvar(pedido("PROTO-1", "ana", "Mercado A"));
            fail("esperava PersistenciaException");
        } catch (PersistenciaException e) {
            // esperado
        }

        rastreador.verificarTudoFechado();
    }

    // ---------------------------------------------------------------- buscarPorComprador

    @Test
    public void buscarCompradorSemPedidosDevolveListaVazia() {
        List<Pedido> pedidos = repo.buscarPorComprador("ana");

        assertNotNull(pedidos);
        assertTrue(pedidos.isEmpty());
    }

    @Test
    public void buscarDevolveSomentePedidosDoComprador() {
        repo.salvar(pedido("PROTO-1", "ana", "Mercado A"));
        repo.salvar(pedido("PROTO-1", "bia", "Mercado A"));

        List<Pedido> pedidos = repo.buscarPorComprador("ana");

        assertEquals(1, pedidos.size());
        assertEquals("ana", pedidos.get(0).getCompradorId());
    }

    @Test
    public void buscarDevolveTodosOsPedidosDoComprador() {
        repo.salvar(pedido("PROTO-1", "ana", "Mercado A"));
        repo.salvar(pedido("PROTO-2", "ana", "Mercado B"));

        Set<String> ids = new HashSet<>();
        for (Pedido p : repo.buscarPorComprador("ana")) {
            ids.add(p.getId());
        }

        assertEquals(Set.of("PROTO-1-ana", "PROTO-2-ana"), ids);
    }

    @Test
    public void buscarComIdNuloNaoDevolvePedidos() {
        repo.salvar(pedido("PROTO-1", "ana", "Mercado A"));

        assertTrue(buscarAceitandoRejeicao(null).isEmpty());
    }

    @Test
    public void buscarComInjecaoSqlNaoDevolvePedidosDeOutros() {
        repo.salvar(pedido("PROTO-1", "ana", "Mercado A"));
        repo.salvar(pedido("PROTO-1", "bia", "Mercado A"));

        assertTrue(buscarAceitandoRejeicao("x' OR '1'='1").isEmpty());
    }

    @Test
    public void buscarComInjecaoSqlNaoAlteraOBanco() {
        repo.salvar(pedido("PROTO-1", "ana", "Mercado A"));

        buscarAceitandoRejeicao("x'; DELETE FROM pedido; --");

        assertEquals(1, repo.buscarPorComprador("ana").size());
    }

    @Test
    public void buscarDevolvePedidosQueNaoPodemSerAlterados() {
        repo.salvar(pedido("PROTO-1", "ana", "Mercado A"));
        Pedido p = repo.buscarPorComprador("ana").get(0);

        try {
            p.getItens().put("LEI-0001", 999);
            fail("getItens() deveria ser imutável");
        } catch (UnsupportedOperationException e) {
            // esperado
        }
        try {
            p.getValoresPorSku().put("LEI-0001", BigDecimal.ZERO);
            fail("getValoresPorSku() deveria ser imutável");
        } catch (UnsupportedOperationException e) {
            // esperado
        }
    }

    @Test
    public void buscarNaoFechaAConexao() throws SQLException {
        repo.buscarPorComprador("ana");

        assertFalse(conexao.isClosed());
    }

    @Test
    public void buscarComConexaoFechadaLancaPersistenciaException() throws SQLException {
        Connection outra = novaConexao();
        PedidoRepositorioJdbc repoOutro = new PedidoRepositorioJdbc(outra);
        outra.close();
        try {
            repoOutro.buscarPorComprador("ana");
            fail("esperava PersistenciaException");
        } catch (PersistenciaException e) {
            assertTrue(e.getCause() instanceof SQLException);
        }
    }

    @Test
    public void buscarFechaTodosOsRecursosJdbc() throws SQLException {
        repo.salvar(pedido("PROTO-1", "ana", "Mercado A"));
        Rastreador rastreador = new Rastreador();
        PedidoRepositorioJdbc rastreado = new PedidoRepositorioJdbc(rastreador.envolver(conexao));

        rastreado.buscarPorComprador("ana");

        rastreador.verificarTudoFechado();
    }

    // ---------------------------------------------------------------- apoio

    private static Connection novaConexao() throws SQLException {
        return DriverManager.getConnection("jdbc:h2:mem:repo-" + UUID.randomUUID());
    }

    /** RN-11: id fora do formato pode devolver lista vazia ou lançar EntradaInvalidaException. */
    private List<Pedido> buscarAceitandoRejeicao(String compradorId) {
        try {
            return repo.buscarPorComprador(compradorId);
        } catch (EntradaInvalidaException e) {
            return List.of();
        }
    }

    /** Único lugar que constrói Pedido: se a classe ficar imutável, só este método muda. */
    private static Pedido pedido(String protocolo, String compradorId, String mercado) {
        Pedido p = new Pedido();
        p.setId(protocolo + "-" + compradorId);
        p.setCompradorId(compradorId);
        p.setMercado(mercado);
        p.setProtocolo(protocolo);
        p.setItens(new HashMap<>(Map.of("LEI-0001", 2, "ARR-0002", 1)));
        p.setValoresPorSku(new HashMap<>(Map.of(
                "LEI-0001", new BigDecimal("5.00"),
                "ARR-0002", new BigDecimal("3.50"))));
        p.setSubtotal(new BigDecimal("8.50"));
        p.setFrete(new BigDecimal("1.25"));
        p.setTotal(new BigDecimal("9.75"));
        return p;
    }

    /**
     * Dublê feito com java.lang.reflect.Proxy (sem Mockito): envolve a conexão real e guarda
     * todo Statement/PreparedStatement e ResultSet criado, para conferir que foram fechados.
     */
    private static final class Rastreador {
        private final List<Statement> statements = new ArrayList<>();
        private final List<ResultSet> resultSets = new ArrayList<>();

        Connection envolver(Connection real) {
            return (Connection) Proxy.newProxyInstance(Rastreador.class.getClassLoader(),
                    new Class<?>[] {Connection.class}, (proxy, metodo, args) -> {
                        Object r = invocar(real, metodo, args);
                        if (r instanceof Statement) {
                            statements.add((Statement) r);
                            return envolverStatement((Statement) r);
                        }
                        return r;
                    });
        }

        private Statement envolverStatement(Statement real) {
            Class<?> tipo = real instanceof CallableStatement ? CallableStatement.class
                    : real instanceof PreparedStatement ? PreparedStatement.class : Statement.class;
            return (Statement) Proxy.newProxyInstance(Rastreador.class.getClassLoader(),
                    new Class<?>[] {tipo}, (proxy, metodo, args) -> {
                        Object r = invocar(real, metodo, args);
                        if (r instanceof ResultSet) {
                            resultSets.add((ResultSet) r);
                        }
                        return r;
                    });
        }

        private static Object invocar(Object alvo, Method metodo, Object[] args) throws Throwable {
            try {
                return metodo.invoke(alvo, args);
            } catch (InvocationTargetException e) {
                throw e.getCause();
            }
        }

        void verificarTudoFechado() throws SQLException {
            for (Statement s : statements) {
                assertTrue("Statement não foi fechado", s.isClosed());
            }
            for (ResultSet rs : resultSets) {
                assertTrue("ResultSet não foi fechado", rs.isClosed());
            }
        }
    }
}
