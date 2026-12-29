# Vídeos do YouTube na aba Notícias

O Nummia mostra os últimos vídeos de canais de investimento usando a YouTube Data API v3. É grátis: a cota é de 10.000 unidades por dia e o Nummia usa cerca de 300. Não pede cartão.

## Criar a chave

1. Abra <https://console.cloud.google.com/projectcreate>, entre com a sua conta Google e crie um projeto chamado `Nummia`.
2. Abra <https://console.cloud.google.com/apis/library/youtube.googleapis.com> com esse projeto selecionado e clique em **Ativar**.
3. Abra <https://console.cloud.google.com/apis/credentials>, clique em **Criar credenciais** e em **Chave de API**.
4. Em **Restrições de API**, escolha **Restringir chave** e marque só **YouTube Data API v3**. Salve e copie a chave.
5. No Render, abra o serviço da API, vá em **Environment**, crie a variável `YOUTUBE_API_KEY` com a chave e salve.

O Render reinicia o serviço e os vídeos aparecem em cerca de um minuto. O log mostra "Vídeos de investimentos: N de 6 canais". Não coloque a chave no código: o repositório é público.

## Trocar ou incluir canais

A lista fica em `VideoChannel.java`. O id (começa com `UC`) está na página do canal, em **Mais > Compartilhar canal > Copiar ID do canal**. Confira se é o canal oficial, porque há cópias com nome parecido.
