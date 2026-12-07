# Relatório do grupo: Compras Coletivas de Supermercado

**Grupo:** _(nome do grupo)_

**Integrantes (8):**
* ARTHUR HENRIQUE VIEIRA, 231034064, @arthurhvieira1
* DAVI EMANUEL RIBEIRO DE OLIVEIRA, 231026616, @daviRoliveira
* ÍGOR VERAS DANIEL, 231026385, @igorvdaniel
* ISABELLA MENDES CHOUKAIRA, 231037692, @isabellachoukaira
* KAUA VALE LEAO, 232014057, @KauaVL
* MARCO MARQUES DE CASTRO, 211062197, @marcomarquesdc
* MARIA EDUARDA DE AMORIM GALDINO, 231026483, @pyramidsf
* YASMIN MOREIRA DO NASCIMENTO, 231012316, @Yasm1nNasc1mento

> Este relatório é o seu roteiro para a defesa oral. Preencha com **fatos verificáveis** (hashes de commit, nomes de testes). Ele não substitui o domínio individual do código.

## 1. Visão geral da arquitetura

No legado, `SistemaCompras.fecharRodada()` concentrava validação, montagem do lote,
cotações, compra, fracionamento e persistência. A implementação atual separa essas
responsabilidades:

- `SistemaCompras` coordena a rodada e conversa com os mercados pela interface `Mercado`.
- `ValidadorEntrada` valida e copia as listas recebidas; as cotações são verificadas antes da seleção.
- `Fracionador` distribui os valores dos itens e do frete entre os compradores pelo método do maior resto.
- `PedidoRepositorio` define a fronteira de persistência; `PedidoRepositorioJdbc` grava e consulta pedidos com JDBC.
- `Pedido` e `ResultadoRodada` representam os dados produzidos; exceções específicas identificam falhas de entrada, cotação, compra e persistência.

```text
listas recebidas -> ValidadorEntrada -> listas pendentes
                                           |
                                           v
                                     SistemaCompras <----> Mercado
                                           |
                                           v
                                      Fracionador
                                           |
                                           v
                                        pedidos
                                      /         \
                                     v           v
                         PedidoRepositorio   ResultadoRodada
                          (persistência)        (retorno)
```

## 2. Code smells e refatorações

> Catálogo levantado na leitura do legado (commit `9a85682`). A coluna de refatoração traz a refatoração **planejada**; "Teste que protegeu" e "Commit" são preenchidos quando ela for aplicada (ou validada).

| # | Smell encontrado (nome do catálogo) | Onde estava | Refatoração aplicada (nome) | Teste que protegeu | Commit |
|---|---|---|---|---|---|
| 1 | Método longo (*Long Method*) | `SistemaCompras.fecharRodada`: agrupa, cota, escolhe, compra, fraciona e persiste num só método | *Extract Method* parcial: `montarLote()`, `cotarESelecionarMercado()` e `realizarCompra()`; fracionamento e persistência continuam no método original | `FecharRodadaParte1Test` (`lote_*`, `escolha_*`, `cotacao_*`); `CompraRodadaTest` | `c10ea05`, `d632ef8`, `1699bac` |
| 2 | Classe com responsabilidades misturadas (*Divergent Change* / *Large Class*) | `SistemaCompras`: validação, cotação, cálculo monetário, rateio e persistência na mesma classe | *Extract Class* (ex.: `Lote`, `Cotacao`, `Fracionador`, `ValidadorEntrada`) | | |
| 3 | Obsessão por primitivos: `double` para dinheiro (*Primitive Obsession*) | `SistemaCompras` linhas 47, 50, 59, 98–111, 115 (`double total`, `doubleValue()`, `Math.round`) | *Replace Primitive with Object* (tipo `Dinheiro` sobre `BigDecimal`, escala 2, `HALF_EVEN`) | | |
| 4 | Números mágicos (*Magic Number*) | `SistemaCompras` linha 47 (`999999999` como "infinito") e linhas 102, 109, 110, 115 (`* 100) / 100.0`) | *Replace Magic Literal* com constante simbólica; eliminar o sentinela com escolha por `min`/`Comparator` | | |
| 5 | Campos públicos (*Public Field* / falta de encapsulamento) | `SistemaCompras` linhas 11–13 (`mercados`, `repo`, `listas`); `ResultadoRodada` linhas 8–11; `PedidoRepositorioJdbc.c` sem `private final` | *Encapsulate Field* em `SistemaCompras`: campos privados; dependências `mercados` e `repo` também `final`. Os campos públicos de `ResultadoRodada` permanecem fora deste refactor | `ContratoApiTest` (API congelada continua compilando) | `4758436` |
| 6 | Estado estático mutável (*Global Data* / *Mutable Data*) | `SistemaCompras` linha 14 (`static int contador`), compartilhado entre instâncias e nunca usado | *Remove Dead Code*: contador removido, sem substituí-lo por estado de instância | Suíte completa (`./test.sh`; sem teste específico, pois o contador não era utilizado) | `4758436` |
| 7 | Código morto (*Dead Code*) | `SistemaCompras` linha 57 (`total += 0`) e o `contador` | *Remove Dead Code*: contador removido neste refactor; `total += 0` já não existe na implementação atual | Suíte completa (`./test.sh`) | `4758436` |
| 8 | Código duplicado (*Duplicated Code*) | Arredondamento `Math.round(x * 100) / 100.0` repetido 4×; montagem de SQL e leitura de `ResultSet` repetidas em `PedidoRepositorioJdbc` | *Extract Method* (`arredondar`, `lerPedido`, `lerItens`) | | |
| 9 | Comentários que mentem (*Comments* como desodorante) | `SistemaCompras` linha 62 ("frete a gente soma depois": o frete nunca entra na comparação); comentários redundantes ("junta todas as listas", "pede cotacao pra todo mundo"); linha 89 ("divide entre os compradores": o frete é dividido igualmente, contrariando RN-07); Javadoc "funciona na maioria dos casos" | *Extract Method* com nome que diz a intenção + remover/corrigir o comentário | | |
| 10 | `null` como sinal (*Null as signal* / falta de *Special Case*) | `SistemaCompras` linhas 24–26 (lista nula ignorada em silêncio), 56–57 (preço ausente vira 0), 46/76 (`vencedor` e `melhorPrecos` começam nulos; `vencedor` nulo gera NPE), 74/82 (`protocolo` nulo), 83/108 (`freteLote` nulo) | *Replace Error Code with Exception* (`EntradaInvalidaException`, `SemCotacaoValidaException`, `CompraNaoRealizadaException`) / *Introduce Special Case* | *Replace Error Code with Exception* (`EntradaInvalidaException`, `SemCotacaoValidaException`, `CompraNaoRealizadaException`) / *Introduce Special Case*; na RN-08, exceções específicas e record `CompraRealizada`, eliminando sentinelas nulas de sucesso | `CompraRodadaTest` (`compra_semCotacaoValidaMantemListas`, `compra_todasFalhamMantemListasParaNovaTentativa`, `compra_rejeitaProtocolosNuloVazioEEmBranco`) | `1a2bf12`, `1699bac` |
| 11 | Exposição de estruturas internas (*Encapsulate Collection* ausente) | `receberLista` guarda o mapa do chamador (linha 27); `p.setItens(l)` compartilha o mesmo mapa (linha 97); `TreeMap` mutável `lote` passado a `cotarPrecosUnitarios` e `melhorPrecos = precos` sem cópia; getters de `Pedido` e `ResultadoRodada` devolvem coleções mutáveis | *Encapsulate Collection* (`Collections.unmodifiableMap` no lote enviado à cotação; cópia defensiva dos preços cotados e da lista de entrada); `Map.copyOf` nos preços enviados à compra | `FecharRodadaParte1Test` (`lote_todosOsMercadosRecebemOMesmoLote`, `cotacao_copiaPrecosAntesDoMercadoAlterarOMapa`); `ReceberListaTest` (`copia_*`); `CompraRodadaTest` (`compra_recebeLoteEPrecosImutaveisSemSkusExtras`, `compra_usaCopiaDosPrecosAnteriorAMutacao`) | `56874bf`, `0f962bd`, `64edc20`, `1a2bf12` |
| 12 | Classe de dados mutável (*Data Class* / *Mutable Data*) | `Pedido`: só getters e setters, montado campo a campo | *Remove Setting Method* + construtor completo (ou `record`) imutável | | |
| 13 | Tratamento de erro engolido / genérico demais | `SistemaCompras` linha 63 (`catch (Throwable)`, captura até `Error`), 77–79 (`printStackTrace`), 86–87 (`catch` vazio); `PedidoRepositorioJdbc` (todo `SQLException` só é impresso) | *Replace catch genérico* por captura específica + exceção com contexto (`PersistenciaException` com causa) | *Replace catch genérico* por captura específica + exceção com contexto (`PersistenciaException` com causa); na compra, captura de `MercadoIndisponivelException` e `RuntimeException`, propagação de `Error` e exceções específicas ao esgotar alternativas | `CompraRodadaTest` (`compra_failoverSegueOrdemDePrecoENome`, `compra_errorPropagaSemFailover`, `compra_todasFalhamMantemListasParaNovaTentativa`) | `1a2bf12` |
| 14 | `System.out` no lugar de logging, com entrada bruta | `SistemaCompras` linhas 23 e 64 (imprime `compradorId`, itens e `nome()` do mercado sem sanitizar) | *Substitute Algorithm*: `java.util.logging` com mensagem genérica em uma linha | | |
| 15 | Nomes ruins (*Mysterious Name*) | `c`, `l`, `m`, `p`, `t`, `r`, `v`, `f`, `sub` em `SistemaCompras`; `s`, `s2`, `rs`, `ri`, `c` em `PedidoRepositorioJdbc` | *Rename Variable* / *Rename Field* | *Rename Variable* / *Rename Field*; na compra, `tentados` passa a `mercadosTentados` | `CompraRodadaTest` | `1699bac` |
| 16 | Laço com `keySet()` + `get()` e `containsKey` manual | `SistemaCompras` linhas 35–43, 90–91, 100–101 | *Replace Loop with Pipeline* / uso de `entrySet()` e `Map.merge` | | |
| 17 | SQL montado por concatenação e recursos JDBC nunca fechados | `PedidoRepositorioJdbc` construtor, `salvar` e `buscarPorComprador` (`Statement`/`ResultSet` sem `close`, sem transação) | *Substitute Algorithm*: `PreparedStatement` parametrizado + `try-with-resources` + transação | `PedidoRepositorioJdbcTest` | `a3eb08e` |
| 18 | Acoplamento temporal / ordem errada de passos | `SistemaCompras` linha 85: o frete é cotado **depois** da compra e fora da escolha do vencedor | *Slide Statements* (cotar frete junto com preços, antes de escolher) | | |
| 19 | Obsessão por primitivos: identificadores (*Primitive Obsession*) | `SistemaCompras.fecharRodada`: `compradorId` e `sku` trafegam como `String`, sem tipo de domínio, no lote e na cotação | *Replace Primitive with Object* / validação estrita por regra de domínio | | |
| 20 | Obsessão por primitivos sem barricada (*Primitive Obsession*) | `SistemaCompras.receberLista` linha 22: `compradorId`, SKU e quantidade entram como `String`/`Integer` soltos e nenhum formato é validado na fronteira (RN-01, RN-02) | *Extract Class*: a validação vira a barricada `ValidadorEntrada`. *Replace Primitive with Object* (`CompradorId`, `Sku`) não foi aplicado | `ReceberListaTest` | `b036d44` |
| 21 | Comentário redundante (*Comments*) | `SistemaCompras` linha 21 (`// recebe a lista de um comprador` repete o nome do método) | Remover o comentário | `ReceberListaTest` | `01657b4` |

## 3. TDD: regra por regra

| Regra | Teste(s) que a especificam | Commit vermelho (`test:`) | Commit verde (`feat:`/`fix:`) | Refatoração posterior |
|---|---|---|---|---|
| RN-01 | `ReceberListaTest` (`comprador_idsNoFormatoSaoAceitos`, `comprador_idsForaDoFormatoLancamEntradaInvalida`) | `583f66b` | `64edc20` | `b036d44` (*Extract Class* `ValidadorEntrada`), `01657b4` |
| RN-02 | `ReceberListaTest`: formato (`lista_*`, `sku_*`, `quantidade_*`), lista única e nenhum rastro (`unica_*`, `rastro_*`), mensagem e log seguros (`mensagem_*`, `log_*`), cópia defensiva (`copia_alterarOMapaDepoisDoEnvioNaoAfetaOLote`, `copia_mapaQueMudaEntreLeiturasGuardaOQueFoiValidado`) | `583f66b` | `64edc20` | `b036d44` (*Extract Class* `ValidadorEntrada`), `01657b4` |
| RN-03 | `FecharRodadaParte1Test` (`lote_todosOsMercadosRecebemOMesmoLote`) | `6d30b3b` | `56874bf` | `c10ea05` (*Extract Method* `montarLote`) |
| RN-04 | `FecharRodadaParte1Test` (`escolha_mercadoIndisponivelEDescartado`, `escolha_mercadoComRuntimeExceptionEDescartado`, `escolha_descartaCotacaoQueNaoTemTodosOsSkus`, `escolha_descartaMapaDePrecosNulo`, `escolha_descartaPrecoNulo`, `escolha_descartaPrecoAbaixoDeUmCentavo`, `escolha_descartaFreteNulo`, `escolha_descartaFreteNegativo`, `escolha_descartaMercadoIndisponivelAoCalcularFrete`, `escolha_descartaRuntimeExceptionAoCalcularFrete`, `escolha_descartaNomeNulo`, `escolha_descartaNomeEmBranco`, `cotacao_consultaFreteDeCadaMercado`, `cotacao_ErrorPropaga`, `cotacao_ErrorNoFretePropaga`, `cotacao_copiaPrecosAntesDoMercadoAlterarOMapa`, `cotacao_mercadoInvalidoRegistraAvisoSemDadosDoMercado`) | `6d30b3b`, `afbae69` | `0f962bd` | `d632ef8` (`cotarESelecionarMercado()`) |
| RN-05 | `FecharRodadaParte1Test` (`escolha_consideraFreteNaEscolhaDoMercado`, `escolha_arredondaCadaSkuAntesDeSomar`, `escolha_arredondaPrecoComHalfEvenSemEmpate`, `escolha_arredondaFreteComHalfEven`) | `6d30b3b` | `3d173fe` | `d632ef8` (`cotarESelecionarMercado()`) |
| RN-06 | `FecharRodadaParte1Test` (`escolha_empateEscolheNomeAlfabeticamenteMenor`) | `6d30b3b` | `75b4a27` | `d632ef8` (`cotarESelecionarMercado()`) |
| RN-07 | `FracionamentoRodadaTest` (`fracionamento_maiorRestoDistribuiCentavosPorQuantidade`, `fracionamento_empateDeRestoFavoreceMenorId`, `frete_eProporcionalAoSubtotalNaoAQuantidade`, `frete_maiorRestoEdesempateAlfabetico`, `fracionamento_conservaCadaSkuEtotalDoLote`, `fracionamento_maiorRestoNaoSegueArredondamentoIndividual`) | `8e23748`, `df321df` (complementação) | `37e6826` | `b52226` (*Extract Class* `Fracionador`) |
| RN-08 | `CompraRodadaTest` (`compra_sucessoNaoTentaOutrosMercados`, `compra_failoverSegueOrdemDePrecoENome`, `compra_rejeitaProtocolosNuloVazioEEmBranco`, `compra_todasFalhamMantemListasParaNovaTentativa`, `compra_semCotacaoValidaMantemListas`, `compra_errorPropagaSemFailover`, `compra_recebeLoteEPrecosImutaveisSemSkusExtras`, `compra_usaCopiaDosPrecosAnteriorAMutacao`) | `dcdc328` | `1a2bf12` | `1699bac` |
| RN-09 | `FracionamentoRodadaTest` (`resultado_pedidosOrdenadosComIdentificacaoCorreta`, `resultado_compradorUnicoRecebeTodoValorEFreteComEscalaDois`, `fracionamento_conservaCadaSkuEtotalDoLote`) | `8e23748`, `df321df` (complementação da suíte) | `37e6826` | `b52226` (*Extract Class* `Fracionador`) |
| RN-10 | `FracionamentoRodadaTest` (`encerramento_semListasLancaIllegalStateException`, `encerramento_sucessoConsomeListasEPermiteNovaRodada`, `persistencia_salvaPedidosEmOrdemCrescente`, `persistencia_falhaNaoImpedeSalvarDemaisPedidos`, `persistencia_excecaoPreservaContextoCausaESuprimidas`, `encerramento_falhaDePersistenciaNaoPermiteRecomprarLote`) | `c8e39e2` | `d9a2597` | `b52226` (refatoração do fluxo de fracionamento; os seis testes de encerramento permaneceram inalterados) |
| RN-11 | `PedidoRepositorioJdbcTest` (`salvarGravaTextoLiteralmenteMesmoComAspasESql`, `buscarComInjecaoSql*`, `salvarGravaTextoLongoSemCortarNemFalhar`) — parte do repositório | `4602f8b`; textos longos: `2130bcf` | `a3eb08e`; textos longos: `f8c7fd9` | |
| RN-12 | `PedidoRepositorioJdbcTest` (`salvarComFalha*`, `salvarComErroInesperadoDesfazPedidoERestauraAutocommit`, `*FechaTodosOsRecursosJdbc`, `*LancaPersistenciaException`, `buscarDevolvePedidosQueNaoPodemSerAlterados`) — parte do repositório; `FracionamentoRodadaTest.resultado_colecoesRetornadasSaoImutaveis` — coleções de `Pedido` e `ResultadoRodada` | `4602f8b`; falha que não é `SQLException`: `66d8c86`; coleções: `df321df` | `a3eb08e`; falha que não é `SQLException`: `264bd0d`; coleções: `75ff1c5`, `4044ad8`, `d24aa05` | `b52226` (regressão das coleções; sem refatoração específica adicional dos getters/setters) |

## 4. Defesas: técnica, lugar, ataque e teste

| Técnica defensiva | Onde foi aplicada | Problema que evita | Teste que ataca a defesa | Custo / efeito colateral |
|---|---|---|---|---|
| Barricada | `ValidadorEntrada` (em `SistemaCompras.receberLista`) e `SistemaCompras.fecharRodada()` (valida nome, mapa de preços, preço mínimo por SKU e frete; descarta `MercadoIndisponivelException` e `RuntimeException`, sem capturar `Error`) | Impede entradas inválidas/hostis na lista e cotações inválidas na escolha, preservando erros graves para propagação | `comprador_idsForaDoFormatoLancamEntradaInvalida`, `sku_foraDoFormatoLancaEntradaInvalida`, `quantidade_foraDe1a999LancaEntradaInvalida`, `escolha_descartaCotacaoQueNaoTemTodosOsSkus`, `escolha_descartaPrecoAbaixoDeUmCentavo`, `escolha_descartaFreteNegativo`, `escolha_descartaNomeNulo`, `cotacao_ErrorPropaga`, `cotacao_ErrorNoFretePropaga` | Validação na fronteira e descarte de cotações inválidas |
| Fail fast / pré-condição | `PedidoRepositorioJdbc` (construtor): conexão nula lança `IllegalArgumentException` | `NullPointerException` sem contexto ao criar o esquema, que não diz qual argumento estava errado | `construtorComConexaoNulaFalhaImediatamente` | Uma verificação a mais no construtor |
| Asserção | | | | |
| Exceção com contexto | `PedidoRepositorioJdbc` (construtor, `salvar`, `buscarPorComprador`) | `SQLException` engolida com `printStackTrace`; falha silenciosa | `salvarIdDuplicadoLancaPersistenciaExceptionComSQLExceptionComoCausa`, `construtorComConexaoFechadaLancaPersistenciaException`, `buscarComConexaoFechadaLancaPersistenciaException` | Quem chama passa a tratar `PersistenciaException` |
| Cópia defensiva / imutabilidade | `ValidadorEntrada.validarLista` (cópia única + mapa imutável) e `SistemaCompras.fecharRodada()` (cópia imediata dos preços dos SKUs e lote imutável) | Alterações posteriores no mapa de entrada ou no mapa do mercado não afetam a rodada | `copia_alterarOMapaDepoisDoEnvioNaoAfetaOLote`, `copia_mapaQueMudaEntreLeiturasGuardaOQueFoiValidado`, `cotacao_copiaPrecosAntesDoMercadoAlterarOMapa`, `lote_todosOsMercadosRecebemOMesmoLote` | Uma cópia por lista/cotação |
| `try-with-resources` | `PedidoRepositorioJdbc`: todo `Statement`, `PreparedStatement` e `ResultSet` | Vazamento de recursos JDBC, inclusive no caminho de falha | `salvarFechaTodosOsRecursosJdbc`, `salvarComFalhaFechaTodosOsRecursosJdbc`, `buscarFechaTodosOsRecursosJdbc` (dublê com `java.lang.reflect.Proxy`) | Nenhum relevante |
| Consulta parametrizada | `PedidoRepositorioJdbc`: todos os `INSERT` e `SELECT` | Injeção de SQL; texto com aspas que quebra o SQL | `buscarComInjecaoSqlNaoDevolvePedidosDeOutros`, `buscarComInjecaoSqlNaoAlteraOBanco`, `salvarGravaTextoLiteralmenteMesmoComAspasESql` | Nenhum relevante |
| Log seguro | `ValidadorEntrada.rejeicao` e `SistemaCompras.registrarCotacaoInvalida()`: `WARNING` via `java.util.logging` com mensagem genérica em uma linha, sem entrada bruta | *Log injection* (`\n` forjando linhas) e vazamento de dados sensíveis/externos no log | `log_rejeicaoEhRegistradaComWarningEmUmaLinhaSemAEntradaBruta`, `mensagem_naoContemOIdentificadorNemOSkuRejeitado`, `cotacao_mercadoInvalidoRegistraAvisoSemDadosDoMercado` | Diagnóstico sem o valor rejeitado/nome do mercado no log |
| Barricada | `SistemaCompras.realizarCompra()` | Impede que protocolos nulos, vazios ou em branco sejam aceitos como compras válidas | `compra_rejeitaProtocolosNuloVazioEEmBranco` | Validação do protocolo a cada tentativa |
| Fail-over | `SistemaCompras.realizarCompra()` | Evita que a indisponibilidade de um mercado impeça a compra em outro mercado válido | `compra_failoverSegueOrdemDePrecoENome`, `compra_sucessoNaoTentaOutrosMercados` | Possibilidade de múltiplas chamadas aos mercados |
| Exceções específicas | `SistemaCompras.realizarCompra()` | Distingue ausência de cotação válida de falha em todas as compras, preservando as listas para nova tentativa | `compra_semCotacaoValidaMantemListas`, `compra_todasFalhamMantemListasParaNovaTentativa` | O chamador precisa tratar as exceções |
| Cópia defensiva / imutabilidade | Mapas enviados a `Mercado.comprar()` | Impede alterações indevidas no lote e nos preços utilizados na compra | `compra_recebeLoteEPrecosImutaveisSemSkusExtras`, `compra_usaCopiaDosPrecosAnteriorAMutacao` | Cópia dos preços e proteção dos mapas |

## 5. Onde NÃO aplicamos defesa (e por quê)

_Defesa em excesso também é defeito. Cite pelo menos três lugares onde o grupo decidiu **não** validar ou **não** capturar algo, com a justificativa._

- **Não capturar `Error` durante a compra:** a captura se limita a `MercadoIndisponivelException` e `RuntimeException`, pois erros graves não devem ser mascarados pelo fail-over. Essa decisão é protegida por `compra_errorPropagaSemFailover`.
- **Não rejeitar SKUs extras na cotação:** o sistema valida os preços dos SKUs que estão no lote e ignora chaves adicionais, conforme a RN-04. Rejeitá-las descartaria cotações que a especificação considera válidas. Teste: `escolha_ignoraSkusExtrasNaCotacao`.
- **Adiar a imutabilidade de `Pedido` e `ResultadoRodada`:** mantivemos os setters de `Pedido` e os campos públicos de `ResultadoRodada` para evitar, no fim do trabalho, uma alteração ampla na montagem dos pedidos e na hidratação JDBC. A API congelada exige somente os getters, então isso é uma decisão de escopo e risco do grupo, não uma exigência de compatibilidade; a mutabilidade permanece como limitação conhecida.

## 6. Decisões difíceis e divergências do grupo

### 1. Tipo `Dinheiro` ou `BigDecimal` direto (RN-05 / *Primitive Obsession*, smell #3)

Ao substituir `double` por aritmética exata na RN-05, discutimos criar um *value object* `Dinheiro` ou usar `BigDecimal` diretamente.

- **Alternativa A:** criar `Dinheiro`, encapsulando escala 2 e arredondamento `HALF_EVEN`.
- **Alternativa B:** usar `BigDecimal` nos cálculos de `cotarESelecionarMercado()`, centralizando as constantes e regras de arredondamento.

**Decisão:** alternativa B. A API congelada (`Mercado`, `ResultadoRodada` e `Pedido`) já usa `BigDecimal`, assim como `Fracionador` e `PedidoRepositorioJdbc`. Introduzir `Dinheiro` apenas na primeira parte de `fecharRodada()` exigiria conversões nas fronteiras e aumentaria o acoplamento entre partes do sistema sem benefício prático proporcional para esta entrega.

### 2. `Collections.unmodifiableMap(TreeMap)` ou `Map.copyOf()` no lote (RN-03)

Discutimos como garantir a imutabilidade do lote entregue aos mercados.

- **Alternativa A:** usar `Map.copyOf(lote)`, criando uma cópia imutável.
- **Alternativa B:** montar o lote em um `TreeMap` local e devolvê-lo envolvido por `Collections.unmodifiableMap`; usar `Map.copyOf()` nos preços copiados para a compra.

**Decisão:** alternativa B. O `TreeMap` é local a `montarLote()` e nenhuma referência mutável escapa, então o wrapper impede alterações pelo mercado e preserva a ordem alfabética dos SKUs. `Map.copyOf()` é usado para os preços copiados antes da compra.

## 7. Limitações conhecidas

- **Integração com mercados:** há apenas a interface `Mercado`, sem adaptadores de rede para mercados reais. As chamadas são síncronas e não têm timeout; um mercado que não responde pode bloquear `fecharRodada()`.
- **Concorrência e configuração dos mercados:** `SistemaCompras` não sincroniza chamadas concorrentes a `receberLista()` e `fecharRodada()`. Além disso, mantém a referência à lista de mercados recebida no construtor, sem cópia defensiva; o chamador pode alterá-la depois.
- **Falha após compra confirmada:** as listas são consumidas antes da persistência, e os pedidos são salvos individualmente. Se algum salvamento falhar, o sistema tenta salvar os demais e lança `PersistenciaException`, mas não há fila de retry nem mecanismo de reconciliação automática; os pedidos já salvos permanecem gravados.
- **Mutabilidade dos resultados:** `Pedido` ainda tem setters, e `ResultadoRodada` expõe campos públicos, inclusive a lista interna `pedidos`. Embora `getPedidos()`, `getItens()` e `getValoresPorSku()` devolvam coleções não modificáveis, quem recebe o resultado ainda pode alterar os objetos por esses campos e setters.
- **Limite numérico da persistência:** os valores monetários são gravados em colunas `DECIMAL(19,2)`, mas a regra de cotação não define teto para preço ou frete. Um valor muito alto pode ser aceito e comprado, mas exceder a capacidade da coluna ao persistir.

## 8. Quem fez o quê

| Integrante | Principais contribuições (commits, testes, partes do código) |
|---|---|
| Ígor Veras Daniel | Inicialização do repositório com o código legado (`9a85682`). Primeira parte de `fecharRodada()`, levantamento de *code smells* (`d12153f`); RN-03 — envio do lote como mapa imutável aos mercados na cotação (`56874bf`); RN-04 — testes de cópia de preços e log, validação de cotações, cópia defensiva e log seguro (RED: `afbae69`; GREEN: `0f962bd`); RN-05 — cálculo do total por mercado com `BigDecimal` e `RoundingMode.HALF_EVEN` incluindo o frete (`3d173fe`); RN-06 — desempate de mercados pelo nome (`75b4a27`); extração de `montarLote()` (`c10ea05`) e `cotarESelecionarMercado()` (`d632ef8`). Documentação dos ciclos TDD, refatorações e resolução de conflitos no relatório (`86a2e78`, `7416f1d`, `70ccc28`, `bbcc75d`, `1c6ec01`, `dfb42c3`) e integração de PRs na `main` (`674f5f1`, `dce30ed`). |
| Isabella M. Choukaira | RN-08: criação dos oito testes de `CompraRodadaTest`, implementação da compra com fail-over, tratamento de exceções, validação de protocolos, proteção dos mapas e extração do método `realizarCompra()`. Ciclo TDD: RED (`dcdc328`), GREEN (`1a2bf12`) e REFACTOR (`1699bac`). Documentação dos code smells e das técnicas de programação defensiva aplicadas. |
| Maria Eduarda de A. Galdino | Primeira parte de `fecharRodada()`: criação e ajuste dos testes de caracterização para montagem do lote e cotação (`deae683`, `6d30b3b`); RN-04: testes e validação de cotações, cópia defensiva dos preços e log seguro (RED: `afbae69`; GREEN: `0f962bd`); RN-06: desempate de mercados pelo nome (teste: `6d30b3b`; GREEN: `75b4a27`); refatoração da cotação e seleção do mercado para `cotarESelecionarMercado()` (`d632ef8`). Documentação dos ciclos TDD e da refatoração (`3190a51`, `147c985`, `dfb42c3`). |
| Davi Emanuel R. de Oliveira | `PedidoRepositorioJdbc`, em par com Marco: 24 testes de `PedidoRepositorioJdbcTest` para construtor, `salvar` e `buscarPorComprador` (RED: `4602f8b`); blindagem do repositório (RN-11, RN-12) com `PreparedStatement` parametrizado, `try-with-resources`, transação com rollback e restauração do autocommit, pré-condição de conexão não nula e `SQLException` convertida em `PersistenciaException` (GREEN: `a3eb08e`). Catálogo de code smells do legado (`db4a564`) e registro do ciclo TDD e das defesas do repositório no relatório (`26eec1d`). Abriu o PR #1, primeiro PR do projeto, com os testes e a blindagem do repositório. |
| Marco Marques de Castro | `PedidoRepositorioJdbc`, em par com Davi (coautor de `4602f8b`, `a3eb08e`, `db4a564`, `26eec1d`). RN-12: testes `construtorComConexaoNulaFalhaImediatamente` e `salvarComErroInesperadoDesfazPedidoERestauraAutocommit` (`66d8c86`) e rollback também em `RuntimeException` (GREEN: `264bd0d`). RN-11: teste `salvarGravaTextoLongoSemCortarNemFalhar` (RED: `2130bcf`) e remoção do limite `VARCHAR(200)` (GREEN: `f8c7fd9`). Registro dos novos ciclos no relatório (`7cb8ba1`). Correção de `build.sh`/`test.sh` para Windows (`e8da0ca`, PR #3, ainda aberto). |
| Kauã Vale Leão | `receberLista()`, em par com Arthur (autor de `583f66b`, `bace959`, `64edc20`, `b036d44`, `01657b4`, `77214f3`; Arthur é coautor de todos). RN-01: testes do identificador do comprador (`comprador_idsNoFormatoSaoAceitos`, `comprador_idsForaDoFormatoLancamEntradaInvalida`) (RED: `583f66b`); implementação da validação de comprador e lista em `receberLista`, com cópia defensiva, rejeição sem rastro e log seguro (GREEN: `64edc20`); extração da barricada `ValidadorEntrada` (REFACTOR: `b036d44`). Trabalho integrado na `main` pelo PR #4. |
| Arthur Henrique Vieira | `receberLista()`, em par com Kauã (coautor de `583f66b`, `bace959`, `64edc20`, `b036d44`, `01657b4`, `77214f3`). RN-02: testes da lista de compras — formato de SKU e quantidade, tamanho da lista, nulos, lista duplicada, "nenhum rastro", mensagem e log seguros e cópia defensiva com o `MapaTraicoeiro` (RED: `583f66b`); remoção do comentário redundante (REFACTOR: `01657b4`); catálogo dos code smells de `receberLista` e registro do ciclo TDD e das defesas no relatório (bace959, `77214f3`). |
