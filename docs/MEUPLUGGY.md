# Carteira e extratos automáticos pelo MeuPluggy (só uma conta)

O MeuPluggy (hoje também chamado de Pluggy Passport) é gratuito para ler **os próprios dados**. No Nummia, ele fica ligado para uma única conta; os outros usuários continuam com a planilha da B3. Para liberar a todos, é preciso contratar a Pluggy (`PLUGGY_OPEN_TO_ALL=true`).

## Ligar

1. Entre em <https://passport.pluggy.ai> e conecte a corretora.
2. Abra **Acesso via API**, ative o acesso e marque a conexão da corretora. As telas estão no [guia deles](https://passport.pluggy.ai/api-guide).
3. No Render, abra o serviço da API, vá em **Environment** e crie:
   - `PLUGGY_CLIENT_ID`: o Client ID mostrado lá;
   - `PLUGGY_CLIENT_SECRET`: o Client Secret mostrado lá;
   - `PLUGGY_PERSONAL_EMAIL`: o e-mail da conta no Nummia.
4. No Nummia, abra **Investimentos > Conectar MeuPluggy** e cole o código da conexão (`itemId`). Repita para cada banco ou corretora.

Nunca coloque essas chaves no código: o repositório é público.

## Como funciona

- O Nummia lê os dados às 7h30, 13h30 e 20h30. O MeuPluggy os atualiza cerca de uma vez por dia.
- A carteira do MeuPluggy e a Posição da B3 mostram os mesmos ativos. A tela avisa quando as duas estão presentes e oferece manter só o MeuPluggy.
- Aplicações em RDB, CDB e caixinha do extrato não criam mais investimento quando o mesmo banco está conectado.
- Proventos e preço médio continuam vindo da planilha de Movimentação da B3.
- A autorização vence em um ano. Depois de renovar, use **Trocar código** na conexão, porque o `itemId` pode mudar.
- Desconectar no Nummia não apaga a autorização no MeuPluggy; isso é feito lá.

## Extratos automáticos

Com o banco já conectado, abra **Contas e cartões > Extratos automáticos > Escolher contas**, confira em que conta do Nummia cada extrato vai cair e ligue. Dá para trazer até 12 meses.

- O que já veio por OFX, CSV ou foi digitado é reconhecido por data, valor e texto, e não se repete. O que você apagar no Nummia não volta.
- A tela sugere a conta que já tem esses lançamentos, mesmo que o nome dela não diga o banco, e a API não aceita ligar em outra. Quem já ficou com o extrato em dobro vê um aviso com o botão **Juntar**, mesmo que a conta repetida esteja arquivada: arquivar tira o saldo, mas não os lançamentos.
- O saldo da conta ligada segue o do banco: a cada leitura, o saldo inicial é acertado para os dois baterem, mesmo com meses faltando no histórico. No cartão, vale o limite usado menos as parcelas que ainda vão cair.
- Transferência para si, aplicação, resgate e compra de ações ficam fora de receitas e despesas, como na importação de arquivo.
- Pagamento de fatura vira transferência da conta para o cartão. Os que já estavam como despesa também viram, porque as compras passam a vir no cartão.
- Compras da fatura aberta podem mudar de valor ou sumir até o banco confirmar; o Nummia acompanha.
- Nem todo banco informa o dia do fechamento da fatura. Confira em **Editar** no cartão criado.
- **Desligar e apagar** remove só o que veio pelo extrato automático e devolve os pagamentos de fatura ao que eram.
