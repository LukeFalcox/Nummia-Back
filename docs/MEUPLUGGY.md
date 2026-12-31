# Carteira automática pelo MeuPluggy (só uma conta)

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

- O Nummia lê os dados todo dia às 7h30. O MeuPluggy os atualiza cerca de uma vez por dia.
- A carteira do MeuPluggy e a Posição da B3 mostram os mesmos ativos. A tela avisa quando as duas estão presentes e oferece manter só o MeuPluggy.
- Aplicações em RDB, CDB e caixinha do extrato não criam mais investimento quando o mesmo banco está conectado.
- Proventos e preço médio continuam vindo da planilha de Movimentação da B3.
- A autorização vence em um ano. Depois de renovar, use **Trocar código** na conexão, porque o `itemId` pode mudar.
- Desconectar no Nummia não apaga a autorização no MeuPluggy; isso é feito lá.
