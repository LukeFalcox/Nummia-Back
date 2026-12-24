# Lançar gastos pelo WhatsApp

A pessoa conecta o WhatsApp em **Configurações** e passa a lançar escrevendo `mercado 87`. A leitura
da mensagem é por regras, dentro do Nummia (sem IA e sem serviço de terceiros além da Meta).

Sem as cinco variáveis abaixo, o recurso fica **desligado**: o webhook recusa tudo e o card não aparece.

## Custo

Segundo a [documentação de preços da Meta](https://developers.facebook.com/documentation/business-messaging/whatsapp/pricing)
(conferida em 24/12/2026):

- mensagens que chegam das pessoas são sempre grátis;
- cada número tem **1.000 respostas grátis por mês** (não acumulam); a partir da 1.001ª, são cobradas;
- **sem forma de pagamento cadastrada**, a Meta entrega só as grátis e para. Não há o que cobrar.

Por isso: **não cadastre cartão na Meta**. Além disso, o Nummia para de responder em
`WHATSAPP_MAX_REPLIES_PER_MONTH` (900) no total e `WHATSAPP_MAX_REPLIES_PER_USER` (100) por pessoa. Depois
do teto, os gastos continuam entrando, só sem a confirmação. O Nummia nunca inicia conversa, então não
usa modelos de mensagem.

## O que é preciso ter

- Uma conta no Facebook com verificação em duas etapas.
- Um número que receba SMS ou ligação e **não esteja em uso no WhatsApp** (ou que tenha a conta de
  WhatsApp apagada antes). Não use o número pessoal.
- A verificação da empresa (que pede documentos de empresa registrada) não aparece como exigência para
  receber e responder mensagens. Sem ela, os limites são 2 números e 250 conversas iniciadas por nós
  por dia, o que não afeta este recurso. A Meta pode pedir verificação a qualquer momento.

## Passo a passo

1. Em [developers.facebook.com](https://developers.facebook.com/apps), crie um app com o caso de uso do WhatsApp.
2. Em **WhatsApp > Configuração da API**, adicione o número, confirme o código e anote a
   **identificação do número de telefone**. O nome de exibição passa por análise da Meta.
3. Em **Configurações do app > Básico**, copie a **chave secreta do app**.
4. No Gerenciador de Negócios, em **Usuários do sistema**, crie um e gere um token sem validade com a
   permissão `whatsapp_business_messaging` (e `whatsapp_business_management`).
5. Cadastre no Render:

   | Variável | Valor |
   |---|---|
   | `WHATSAPP_NUMBER` | número com DDI, só dígitos (ex.: `5511999999999`) |
   | `WHATSAPP_PHONE_NUMBER_ID` | identificação do número (passo 2) |
   | `WHATSAPP_ACCESS_TOKEN` | token do usuário do sistema (passo 4) |
   | `WHATSAPP_APP_SECRET` | chave secreta do app (passo 3) |
   | `WHATSAPP_VERIFY_TOKEN` | um texto aleatório criado por você (`openssl rand -hex 24`) |

6. Com a API no ar, em **WhatsApp > Configuração > Webhook**, informe
   `https://api.nummia.app.br/api/whatsapp/webhook` e o mesmo `WHATSAPP_VERIFY_TOKEN`, e assine o campo
   `messages`.
7. Publique o app (modo ativo) e teste: Configurações > Conectar WhatsApp > `mercado 87`.

## O que a pessoa pode escrever

| Mensagem | Resultado |
|---|---|
| `mercado 87`, `87 mercado`, `gastei 87 no mercado` | despesa de hoje, com categoria sugerida |
| `uber 23,50 ontem`, `farmácia 40 28/12` | despesa em outra data |
| `mercado 87 nubank` | usa a conta com esse nome |
| `recebi 500 freela`, `+500 freela` | receita |
| várias linhas (até 10) | um lançamento por linha |
| `desfazer` | apaga os lançamentos da última mensagem (até 24 horas) |
| `ajuda`, `desconectar` | exemplos; desliga o WhatsApp da conta |

Áudio, foto e compra parcelada ainda não são lidos.

## Dados guardados

`whatsapp_links` guarda o telefone e o id que a Meta dá à pessoa; `whatsapp_messages`, só o id da mensagem
(para não lançar duas vezes e para o "desfazer"), por 30 dias. O texto não é guardado nem vai para o log.
Tudo é apagado junto com a conta.
