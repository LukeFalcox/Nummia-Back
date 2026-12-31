# Cotação de ações e FIIs

A tela do ativo mostra a última cotação pela [brapi](https://brapi.dev). O plano grátis dá 1.000 consultas por mês, um código por vez, e não pede cartão. O preço tem pelo menos 15 minutos de atraso e é atualizado a cada 30 minutos, então pode ter até uns 45.

## Criar o token

1. Abra <https://brapi.dev/dashboard>, crie a conta no plano Gratuito e copie o token.
2. No Render, abra o serviço da API, vá em **Environment**, crie a variável `BRAPI_TOKEN` com o token e salve.

Não coloque o token no código: o repositório é público. Sem ele, a tela usa o preço da carteira.

## Como a cota é poupada

A consulta só acontece quando alguém abre a tela de um ativo. A resposta vale para todos por 30 minutos com a bolsa aberta e até o próximo pregão com ela fechada. Se a cota acabar ou a brapi falhar, vale a última cotação conhecida, com a data, ou o preço da carteira.

A brapi [permite mostrar os dados no próprio produto](https://brapi.dev/faq/a-brapi-e-distribuidora-licenciada-da-b3) e guardá-los em cache; não permite repassá-los como API. Ela não é distribuidora licenciada da B3.
