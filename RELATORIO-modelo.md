# Relatório do grupo: Compras Coletivas de Supermercado

**Grupo:** _(nome do grupo)_
**Integrantes (8):** _(nome, matrícula, @usuário no Git)_

> Este relatório é o seu roteiro para a defesa oral. Preencha com **fatos verificáveis** (hashes de commit, nomes de testes). Ele não substitui o domínio individual do código.

## 1. Visão geral da arquitetura

_Em até 10 linhas: antes (o legado) e depois (suas classes e responsabilidades). Um diagrama simples é bem-vindo._

## 2. Code smells e refatorações

> Catálogo levantado na leitura do legado (commit `9a85682`). A coluna de refatoração traz a refatoração **planejada**; "Teste que protegeu" e "Commit" são preenchidos quando ela for aplicada.

| # | Smell encontrado (nome do catálogo) | Onde estava | Refatoração aplicada (nome) | Teste que protegeu | Commit |
|---|---|---|---|---|---|
| 1 | Método longo (*Long Method*) | `SistemaCompras.fecharRodada` (linhas 31–118): agrupa, cota, escolhe, compra, fraciona e persiste num só método | *Extract Method* (agruparLote, cotar, escolherVencedor, comprar, fracionar, persistir) | | |
| 2 | Classe com responsabilidades misturadas (*Divergent Change* / *Large Class*) | `SistemaCompras`: validação, cotação, cálculo monetário, rateio e persistência na mesma classe | *Extract Class* (ex.: `Lote`, `Cotacao`, `Fracionador`, `ValidadorEntrada`) | | |
| 3 | Obsessão por primitivos: `double` para dinheiro (*Primitive Obsession*) | `SistemaCompras` linhas 47, 50, 59, 98–111, 115 (`double total`, `doubleValue()`, `Math.round`) | *Replace Primitive with Object* (tipo `Dinheiro` sobre `BigDecimal`, escala 2, `HALF_EVEN`) | | |
| 4 | Números mágicos (*Magic Number*) | `SistemaCompras` linha 47 (`999999999` como "infinito") e linhas 102, 109, 110, 115 (`* 100) / 100.0`) | *Replace Magic Literal* com constante simbólica; eliminar o sentinela com escolha por `min`/`Comparator` | | |
| 5 | Campos públicos (*Public Field* / falta de encapsulamento) | `SistemaCompras` linhas 11–13 (`mercados`, `repo`, `listas`); `ResultadoRodada` linhas 8–11; `PedidoRepositorioJdbc.c` sem `private final` | *Encapsulate Field* (`private final`) | | |
| 6 | Estado estático mutável (*Global Data* / *Mutable Data*) | `SistemaCompras` linha 14 (`static int contador`), compartilhado entre instâncias e nunca usado | *Remove Dead Code* (ou mover para campo de instância) | | |
| 7 | Código morto (*Dead Code*) | `SistemaCompras` linha 57 (`total += 0`) e o `contador` | *Remove Dead Code* | | |
| 8 | Código duplicado (*Duplicated Code*) | Arredondamento `Math.round(x * 100) / 100.0` repetido 4×; montagem de SQL e leitura de `ResultSet` repetidas em `PedidoRepositorioJdbc` | *Extract Method* (`arredondar`, `lerPedido`, `lerItens`) | | |
| 9 | Comentários que mentem (*Comments* como desodorante) | `SistemaCompras` linha 62 ("frete a gente soma depois": o frete nunca entra na comparação); comentários redundantes ("junta todas as listas", "pede cotacao pra todo mundo"); linha 89 ("divide entre os compradores": o frete é dividido igualmente, contrariando RN-07); Javadoc "funciona na maioria dos casos" | *Extract Method* com nome que diz a intenção + remover/corrigir o comentário | | |
| 10 | `null` como sinal (*Null as signal* / falta de *Special Case*) | `SistemaCompras` linhas 24–26 (lista nula ignorada em silêncio), 56–57 (preço ausente vira 0), 46/76 (`vencedor` e `melhorPrecos` começam nulos; `vencedor` nulo gera NPE), 74/82 (`protocolo` nulo), 83/108 (`freteLote` nulo) | *Replace Error Code with Exception* (`EntradaInvalidaException`, `SemCotacaoValidaException`, `CompraNaoRealizadaException`) / *Introduce Special Case* | | |
| 11 | Exposição de estruturas internas (*Encapsulate Collection* ausente) | `receberLista` guarda o mapa do chamador (linha 27); `p.setItens(l)` compartilha o mesmo mapa (linha 97); o `TreeMap` mutável `lote` é passado a `cotarPrecosUnitarios` e `melhorPrecos = precos` guarda o mapa do mercado sem cópia; getters de `Pedido` e `ResultadoRodada` devolvem coleções mutáveis | *Encapsulate Collection* (cópia defensiva na entrada, `Map.copyOf`/`List.copyOf` na saída) | | |
| 12 | Classe de dados mutável (*Data Class* / *Mutable Data*) | `Pedido`: só getters e setters, montado campo a campo | *Remove Setting Method* + construtor completo (ou `record`) imutável | | |
| 13 | Tratamento de erro engolido / genérico demais | `SistemaCompras` linha 63 (`catch (Throwable)`, captura até `Error`), 77–79 (`printStackTrace`), 86–87 (`catch` vazio); `PedidoRepositorioJdbc` (todo `SQLException` só é impresso) | *Replace catch genérico* por captura específica + exceção com contexto (`PersistenciaException` com causa) | | |
| 14 | `System.out` no lugar de logging, com entrada bruta | `SistemaCompras` linhas 23 e 64 (imprime `compradorId`, itens e `nome()` do mercado sem sanitizar) | *Substitute Algorithm*: `java.util.logging` com mensagem genérica em uma linha | | |
| 15 | Nomes ruins (*Mysterious Name*) | `c`, `l`, `m`, `p`, `t`, `r`, `v`, `f`, `sub` em `SistemaCompras`; `s`, `s2`, `rs`, `ri`, `c` em `PedidoRepositorioJdbc` | *Rename Variable* / *Rename Field* | | |
| 16 | Laço com `keySet()` + `get()` e `containsKey` manual | `SistemaCompras` linhas 35–43, 90–91, 100–101 | *Replace Loop with Pipeline* / uso de `entrySet()` e `Map.merge` | | |
| 17 | SQL montado por concatenação e recursos JDBC nunca fechados | `PedidoRepositorioJdbc` construtor, `salvar` e `buscarPorComprador` (`Statement`/`ResultSet` sem `close`, sem transação) | *Substitute Algorithm*: `PreparedStatement` parametrizado + `try-with-resources` + transação | `PedidoRepositorioJdbcTest` | `a3eb08e` |
| 18 | Acoplamento temporal / ordem errada de passos | `SistemaCompras` linha 85: o frete é cotado **depois** da compra e fora da escolha do vencedor | *Slide Statements* (cotar frete junto com preços, antes de escolher) | | |
| 19 | Obsessão por primitivos: identificadores (*Primitive Obsession*) | `SistemaCompras.fecharRodada`: `compradorId` e `sku` trafegam como `String`, sem tipo de domínio, no lote e na cotação | | | |
| 20 | Obsessão por primitivos sem barricada (*Primitive Obsession*) | `SistemaCompras.receberLista` linha 22: `compradorId`, SKU e quantidade entram como `String`/`Integer` soltos e nenhum formato é validado na fronteira (RN-01, RN-02) | *Extract Class*: a validação vira a barricada `ValidadorEntrada`. *Replace Primitive with Object* (`CompradorId`, `Sku`) não foi aplicado | `ReceberListaTest` | `b036d44` |
| 21 | Comentário redundante (*Comments*) | `SistemaCompras` linha 21 (`// recebe a lista de um comprador` repete o nome do método) | Remover o comentário | `ReceberListaTest` | `01657b4` |

## 3. TDD: regra por regra

| Regra | Teste(s) que a especificam | Commit vermelho (`test:`) | Commit verde (`feat:`/`fix:`) | Refatoração posterior |
|---|---|---|---|---|
| RN-01 | `ReceberListaTest` (`comprador_idsNoFormatoSaoAceitos`, `comprador_idsForaDoFormatoLancamEntradaInvalida`) | `583f66b` | `64edc20` | `b036d44` (*Extract Class* `ValidadorEntrada`), `01657b4` |
| RN-02 | `ReceberListaTest`: formato (`lista_*`, `sku_*`, `quantidade_*`), lista única e nenhum rastro (`unica_*`, `rastro_*`), mensagem e log seguros (`mensagem_*`, `log_*`), cópia defensiva (`copia_alterarOMapaDepoisDoEnvioNaoAfetaOLote`, `copia_mapaQueMudaEntreLeiturasGuardaOQueFoiValidado`) | `583f66b` | `64edc20` | `b036d44` (*Extract Class* `ValidadorEntrada`), `01657b4` |
| RN-03 | | | | |
| RN-04 | | | | |
| RN-05 | | | | |
| RN-06 | | | | |
| RN-07 | | | | |
| RN-08 | | | | |
| RN-09 | | | | |
| RN-10 | | | | |
| RN-11 | `PedidoRepositorioJdbcTest` (`salvarGravaTextoLiteralmenteMesmoComAspasESql`, `buscarComInjecaoSql*`, `salvarGravaTextoLongoSemCortarNemFalhar`) — parte do repositório | `4602f8b`; textos longos: `2130bcf` | `a3eb08e`; textos longos: `f8c7fd9` | |
| RN-12 | `PedidoRepositorioJdbcTest` (`salvarComFalha*`, `salvarComErroInesperadoDesfazPedidoERestauraAutocommit`, `*FechaTodosOsRecursosJdbc`, `*LancaPersistenciaException`, `buscarDevolvePedidosQueNaoPodemSerAlterados`) — parte do repositório | `4602f8b`; falha que não é `SQLException`: `66d8c86` | `a3eb08e`; falha que não é `SQLException`: `264bd0d` | |

## 4. Defesas: técnica, lugar, ataque e teste

| Técnica defensiva | Onde foi aplicada | Problema que evita | Teste que ataca a defesa | Custo / efeito colateral |
|---|---|---|---|---|
| Barricada | `ValidadorEntrada`, chamado no início de `SistemaCompras.receberLista` | Comprador, SKU ou quantidade inválidos (ou hostis) chegando ao lote, aos mercados e ao banco | `comprador_idsForaDoFormatoLancamEntradaInvalida`, `sku_foraDoFormatoLancaEntradaInvalida`, `quantidade_foraDe1a999LancaEntradaInvalida`, `lista_*`, `rastro_*` | Uma regex e um laço de até 20 itens por lista; em troca, o resto do sistema não precisa revalidar |
| Fail fast / pré-condição | `PedidoRepositorioJdbc` (construtor): conexão nula lança `IllegalArgumentException` | `NullPointerException` sem contexto ao criar o esquema, que não diz qual argumento estava errado | `construtorComConexaoNulaFalhaImediatamente` | Uma verificação a mais no construtor |
| Asserção | | | | |
| Exceção com contexto | `PedidoRepositorioJdbc` (construtor, `salvar`, `buscarPorComprador`) | `SQLException` engolida com `printStackTrace`; falha silenciosa | `salvarIdDuplicadoLancaPersistenciaExceptionComSQLExceptionComoCausa`, `construtorComConexaoFechadaLancaPersistenciaException`, `buscarComConexaoFechadaLancaPersistenciaException` | Quem chama passa a tratar `PersistenciaException` |
| Cópia defensiva / imutabilidade | `ValidadorEntrada.validarLista`: lê o mapa do chamador **uma única vez** (`new HashMap<>(itens)`), valida a cópia e guarda `Collections.unmodifiableMap` | Validar uma coisa e guardar outra: mapa alterado depois do envio, por outra *thread* ou por uma implementação maliciosa | `copia_alterarOMapaDepoisDoEnvioNaoAfetaOLote`, `copia_mapaQueMudaEntreLeiturasGuardaOQueFoiValidado` | Uma cópia de no máximo 20 entradas por lista |
| `try-with-resources` | `PedidoRepositorioJdbc`: todo `Statement`, `PreparedStatement` e `ResultSet` | Vazamento de recursos JDBC, inclusive no caminho de falha | `salvarFechaTodosOsRecursosJdbc`, `salvarComFalhaFechaTodosOsRecursosJdbc`, `buscarFechaTodosOsRecursosJdbc` (dublê com `java.lang.reflect.Proxy`) | Nenhum relevante |
| Consulta parametrizada | `PedidoRepositorioJdbc`: todos os `INSERT` e `SELECT` | Injeção de SQL; texto com aspas que quebra o SQL | `buscarComInjecaoSqlNaoDevolvePedidosDeOutros`, `buscarComInjecaoSqlNaoAlteraOBanco`, `salvarGravaTextoLiteralmenteMesmoComAspasESql` | Nenhum relevante |
| Log seguro | `ValidadorEntrada.rejeicao`: `WARNING` via `java.util.logging` com motivo fixo; a mensagem da `EntradaInvalidaException` também é genérica | *Log injection* (`\n` forjando linhas) e vazamento de dado sensível no log ou na mensagem | `log_rejeicaoEhRegistradaComWarningEmUmaLinhaSemAEntradaBruta`, `mensagem_naoContemOIdentificadorNemOSkuRejeitado` | Diagnóstico menos detalhado: o log diz o motivo, mas não qual valor foi rejeitado |

## 5. Onde NÃO aplicamos defesa (e por quê)

_Defesa em excesso também é defeito. Cite pelo menos três lugares onde o grupo decidiu **não** validar ou **não** capturar algo, com a justificativa._

## 6. Decisões difíceis e divergências do grupo

_Pelo menos duas decisões em que houve discordância, as alternativas e o critério usado._

## 7. Limitações conhecidas

_O que o sistema ainda não protege. Honestidade vale ponto na defesa._

## 8. Quem fez o quê

| Integrante | Principais contribuições (commits, testes, partes do código) |
|---|---|
| | |
