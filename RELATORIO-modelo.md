# Relatório do grupo: Compras Coletivas de Supermercado

**Grupo:** _(nome do grupo)_
**Integrantes (8):** _(nome, matrícula, @usuário no Git)_

> Este relatório é o seu roteiro para a defesa oral. Preencha com **fatos verificáveis** (hashes de commit, nomes de testes). Ele não substitui o domínio individual do código.

## 1. Visão geral da arquitetura

_Em até 10 linhas: antes (o legado) e depois (suas classes e responsabilidades). Um diagrama simples é bem-vindo._

## 2. Code smells e refatorações

| # | Smell encontrado (nome do catálogo) | Onde estava | Refatoração aplicada (nome) | Teste que protegeu | Commit |
|---|---|---|---|---|---|
| # | Smell encontrado (nome do catálogo) | Onde estava | Refatoração aplicada (nome) | Teste que protegeu | Commit |
|---|---|---|---|---|---|
| 1 | **Método longo** (*Long Method*) e **Responsabilidades misturadas** (*Large Class*) | `SistemaCompras.fecharRodada()` (agrupa lote, cota, escolhe vencedor, compra, fraciona e persiste no mesmo método) | | | |
| 2 | **Estado estático** (*Global Data*) e **Código morto** (*Dead Code*) | `SistemaCompras.contador` (`static int contador = 0;` incrementado em `fecharRodada()` e nunca usado) | | | |
| 3 | **Campos públicos** (*Mutable Data*) | `SistemaCompras` — atributos `public mercados` e `public listas` usados na montagem do lote e na cotação | | | |
| 4 | **Uso de `double` para dinheiro** (*Primitive Obsession*) | `SistemaCompras.fecharRodada()` — variáveis `melhorTotal`, `total` e cálculo `p.doubleValue() * lote.get(sku)` | | | |
| 5 | **Obsessão por primitivos** (*Primitive Obsession*) | `SistemaCompras.fecharRodada()` — `compradorId` e `sku` trafegando como `String` sem tipo de domínio no lote e na cotação | | | |
| 6 | **Número mágico** (*Magic Number*) | `SistemaCompras.fecharRodada()` — sentinela `double melhorTotal = 999999999;` | | | |
| 7 | **`null` como sinal** (*Special Case*) | `SistemaCompras.fecharRodada()` — `vencedor = null`, `melhorPrecos = null` e `if (p == null) { total += 0; }` | | | |
| 8 | **Comentário que mente** (*Comments*) | `SistemaCompras.fecharRodada()` — `// frete a gente soma depois` (o frete nunca entra na comparação) e comentários redundantes (`// junta todas as listas`, `// pede cotacao pra todo mundo`) | | | |
| 9 | **Exposição de estruturas internas** (*Mutable Data*) | `SistemaCompras.fecharRodada()` — `TreeMap` mutável `lote` passado a `m.cotarPrecosUnitarios(lote)` e atribuição direta `melhorPrecos = precos` sem cópia defensiva | | | |
| 10 | **Nomes crípticos** (*Mysterious Name*) | `SistemaCompras.fecharRodada()` — variáveis locais `c`, `l`, `m`, `p` e `t` | | | |

## 3. TDD: regra por regra

| Regra | Teste(s) que a especificam | Commit vermelho (`test:`) | Commit verde (`feat:`/`fix:`) | Refatoração posterior |
|---|---|---|---|---|
| RN-01 | | | | |
| RN-02 | | | | |
| RN-03 | | | | |
| RN-04 | | | | |
| RN-05 | | | | |
| RN-06 | | | | |
| RN-07 | | | | |
| RN-08 | | | | |
| RN-09 | | | | |
| RN-10 | | | | |
| RN-11 | | | | |
| RN-12 | | | | |

## 4. Defesas: técnica, lugar, ataque e teste

| Técnica defensiva | Onde foi aplicada | Problema que evita | Teste que ataca a defesa | Custo / efeito colateral |
|---|---|---|---|---|
| Barricada | | | | |
| Fail fast / pré-condição | | | | |
| Asserção | | | | |
| Exceção com contexto | | | | |
| Cópia defensiva / imutabilidade | | | | |
| `try-with-resources` | | | | |
| Consulta parametrizada | | | | |
| Log seguro | | | | |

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
