# Dados da tela do ativo

`GET /api/investments/{id}/details` junta três fontes, todas sem custo:

- **Preço**: saldo dividido pela quantidade, da carteira da própria pessoa (B3 ou MeuPluggy), ou a cotação da bolsa pela brapi, se o `BRAPI_TOKEN` estiver configurado ([como criar](COTACOES.md)).
- **FIIs**: informes mensal e trimestral da [CVM](https://dados.cvm.gov.br/dataset/fii-doc-inf_mensal).
- **Empresas**: formulário cadastral (FCA) e balanços (ITR e DFP) da CVM.

Os arquivos têm licença ODbL: a tela precisa citar a CVM como fonte. São baixados uma vez por semana e só o resultado fica no banco (`asset_fundamentals`). `ASSET_FUNDAMENTALS_ENABLED=false` desliga a busca.

## Contas

| Dado | Conta |
| --- | --- |
| P/VP | preço ÷ valor patrimonial da cota ou ação |
| P/L | preço ÷ lucro por ação de 12 meses (só com lucro) |
| Lucro de 12 meses | acumulado do último ITR + ano anterior (DFP) − mesmo acumulado do ano anterior |
| ROE | lucro de 12 meses ÷ patrimônio líquido, os dois sem os minoritários |
| Dividend yield | o que o ativo pagou por cota em 12 meses ÷ preço, da Movimentação da B3; sem ela, nos FIIs, a soma do que o fundo informou à CVM e, nas empresas, dividendos e JCP pagos no fluxo de caixa de 12 meses ÷ ações ÷ preço |
| Taxa de administração | soma do que o fundo pagou em 12 meses, em % do patrimônio |
| Último rendimento | o último pago à pessoa; sem ele, o % do mês × cota do mês anterior |

## Quando o dado fica de fora

Os arquivos têm erros de preenchimento. Melhor nenhum número que um errado:

- valor da cota que não bate com patrimônio ÷ cotas (tolerância de 2%);
- rendimento mensal negativo ou acima de 3%, ou algum dos 12 meses sem informe;
- rendimento por cota que não bate com o total a distribuir do informe (tolerância de 2%);
- taxa de administração abaixo de 0,2% ou acima de 3% ao ano;
- dividendos de empresa que não separa essa conta no fluxo de caixa, ou rendimento acima de 40%;
- mandato do fundo: a coluna vem vazia para todos os fundos;
- vacância de 100% em imóvel que dá receita (o fundo informou a ocupação);
- quantidade de ações que não bate com o lucro por ação publicado (algumas empresas informam em milhares);
- ON e PN com lucro por ação muito diferente;
- P/VP e P/L depois de desdobro, grupamento ou bonificação posteriores ao informe.

Dois fundos com o mesmo código: vale quem usou primeiro. Fundos que trocaram de código e mantêm o ISIN antigo ficam em `RENAMED`, em `FundReports`.
