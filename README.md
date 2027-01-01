# NUMMIA — Back-End

API REST da **NUMMIA**, plataforma de gestão financeira pessoal com automações e agentes de Inteligência Artificial.

| Tecnologia | Uso |
|---|---|
| Java 21 + Spring Boot 4 | APIs REST |
| Spring Security + JWT (HS256) | Autenticação stateless com access/refresh token |
| PostgreSQL + Flyway | Banco de dados e versionamento do schema |
| springdoc-openapi | Swagger UI em `/swagger-ui.html` |
| JUnit 5 + MockMvc + H2 | Testes automatizados |
| Docker / GitHub Actions | Ambiente padronizado e CI |

## Como rodar

O banco padrão atual é o **Supabase** (perfil `supabase`, ativo por padrão). A senha vem **somente** da variável `DB_PASSWORD` (Supabase > Project Settings > Database) — nunca a coloque em arquivos versionados.

### Opção 1 — Local com Maven

```bash
export DB_PASSWORD='senha-do-supabase'
./mvnw spring-boot:run          # perfis dev + supabase
```

### Opção 2 — Docker

```bash
cp .env.example .env            # preencha DB_PASSWORD e JWT_SECRET
docker compose up --build
```

### Usando um PostgreSQL local em vez do Supabase

```bash
docker compose --profile local-db up -d postgres
SPRING_PROFILES_ACTIVE=dev ./mvnw spring-boot:run
```

### Observações sobre o Supabase

- As tabelas ficam no schema **`nummia`**, não em `public`, para não serem expostas pela API REST automática do Supabase (PostgREST). O Flyway cria o schema na primeira execução.
- A conexão usa `sslmode=require`.
- O host direto `db.<projeto>.supabase.co` só tem **IPv6** nos planos sem o add-on de IPv4. Se a sua rede não tiver IPv6 (erro `UnknownHostException` ou timeout), use o **Session Pooler** (porta 5432) do painel *Connect* do Supabase:
  `DB_URL=jdbc:postgresql://aws-0-<regiao>.pooler.supabase.com:5432/postgres?sslmode=require` e `DB_USERNAME=postgres.<id-do-projeto>`. Evite o Transaction Pooler (porta 6543).

- Swagger: http://localhost:8080/swagger-ui.html
- Health check: http://localhost:8080/actuator/health
- Testes: `./mvnw test` (usa H2 em memória, não precisa de banco)

### Variáveis de ambiente

| Variável | Descrição | Padrão |
|---|---|---|
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | Conexão PostgreSQL | Supabase do projeto, `postgres` / — |
| `DB_SCHEMA` | Schema das tabelas no perfil `supabase` | `nummia` |
| `JWT_SECRET` | Segredo HS256 (mín. 32 caracteres). **Obrigatório fora do perfil dev** | — |
| `JWT_ACCESS_TTL` / `JWT_REFRESH_TTL` | Validade dos tokens | `15m` / `30d` |
| `CORS_ALLOWED_ORIGINS` | Origens do Front-End (separadas por vírgula) | `http://localhost:5173` |
| `AI_WEBHOOK_URL`, `AI_API_KEY`, `AI_TIMEOUT` | Serviço de IA (n8n/LangGraph/Python) | vazio = assistente local |
| `AUTOMATION_WEBHOOK_URL`, `AUTOMATION_WEBHOOK_SECRET` | Webhook de eventos para o n8n | vazio = desativado |
| `SWAGGER_ENABLED` | Habilita Swagger no perfil `prod` | `false` |
| `SENTRY_DSN` | DSN do projeto no Sentry: erros 500 e falhas dos agendadores viram alerta | vazio = desligado |
| `SENTRY_ENVIRONMENT` | Ambiente mostrado no Sentry | `production` |
| `PLUGGY_CLIENT_ID`, `PLUGGY_CLIENT_SECRET` | Credenciais da Pluggy (Open Finance na aba Investimentos) | vazio = só lançamento manual |
| `PLUGGY_PERSONAL_EMAIL` | Única conta que conecta os próprios investimentos pelo MeuPluggy ([passo a passo](docs/MEUPLUGGY.md)) | vazio = ninguém |
| `PLUGGY_OPEN_TO_ALL` | Libera o Open Finance para todos os usuários (exige o plano pago da Pluggy) | `false` |
| `PLUGGY_INCLUDE_SANDBOX` | Mostra as instituições de teste da Pluggy no widget | `false` |
| `PREMIUM_TRIAL_DAYS` | Dias de Premium grátis no cadastro, sem cartão | `14` (0 = sem teste) |
| `FREE_MAX_HOUSEHOLD_PEOPLE` | Pessoas na conta família no plano Grátis, contando o dono | `2` (0 ou 1 = só Premium) |
| `FREE_MAX_OPEN_FINANCE_CONNECTIONS` | Instituições conectadas no plano Grátis | `0` (só Premium) |
| `CRYPTO_PRICES_ENABLED` | Atualiza o valor das criptomoedas lançadas com quantidade (API pública do Mercado Bitcoin, sem chave) | `true` |
| `INVESTMENT_NEWS_ENABLED` | Busca as notícias de investimentos (RSS do InfoMoney e da Agência Brasil, sem chave) e envia o aviso diário | `true` |
| `ASSET_FUNDAMENTALS_ENABLED` | Busca toda semana os dados de FIIs e empresas nos dados abertos da CVM (sem chave), para a tela de cada ativo ([como funciona](docs/DADOS-DOS-ATIVOS.md)) | `true` |
| `BRAPI_TOKEN` | Cotação de ações e FIIs na tela de cada ativo ([passo a passo](docs/COTACOES.md)) | vazio = preço da carteira |
| `YOUTUBE_API_KEY` | Vídeos de canais de investimento na aba Notícias ([passo a passo](docs/YOUTUBE.md)) | vazio = sem vídeos |
| `WHATSAPP_NUMBER`, `WHATSAPP_PHONE_NUMBER_ID`, `WHATSAPP_ACCESS_TOKEN`, `WHATSAPP_APP_SECRET`, `WHATSAPP_VERIFY_TOKEN` | Lançar gastos pelo WhatsApp ([passo a passo](docs/WHATSAPP.md)) | vazio = desligado |
| `WHATSAPP_MAX_REPLIES_PER_MONTH`, `WHATSAPP_MAX_REPLIES_PER_USER` | Teto mensal de respostas no WhatsApp, total e por pessoa | `900` / `100` |

## Arquitetura

Organização **por funcionalidade** (`com.devfalco.nummia.<módulo>`), cada módulo com entidade, repositório, serviço, controller e DTOs:

```
auth/          cadastro, login, refresh token com rotação, logout
user/          perfil, preferências, troca de senha, exclusão de conta (LGPD)
account/       contas financeiras e cartões, saldo calculado
category/      categorias de receita/despesa (14 padrão criadas no cadastro)
transaction/   receitas, despesas e transferências, filtros e paginação
budget/        orçamento mensal por categoria (OK / WARNING / EXCEEDED)
goal/          metas financeiras, aportes/resgates, valor mensal necessário; diário de aportes (plano de cada mês)
dashboard/     indicadores consolidados para a tela inicial
analysis/      Agente de Análise e Planejamento (regras de negócio)
assistant/     Agente Financeiro (chat) + integração com o serviço de IA
notification/  Agente de Notificações (alertas, lembretes, resumo mensal)
automation/    envio de eventos assinados (HMAC) para o n8n
audit/         registro de operações relevantes
```

Princípios do planejamento aplicados:

- **Isolamento por usuário:** toda consulta é filtrada pelo `sub` do JWT; acessar dados de outro usuário retorna `404`.
- **Cálculos no Back-End, interpretação na IA:** saldos, comparações, anomalias e recomendações são calculados em `AnalysisService`. A IA recebe apenas o resultado.
- **IA sem acesso ao banco e somente leitura:** o assistente não cria, altera nem exclui dados financeiros. Ele só guarda a conversa e a divisão da carteira que a pessoa escolhe.
- **Minimização de dados (LGPD):** o contexto enviado à IA não contém nome nem e-mail; `GET /api/assistant/context` mostra exatamente o que é compartilhado. `DELETE /api/users/me` apaga a conta e todos os dados.
- **Segurança:** BCrypt, refresh tokens opacos armazenados como hash SHA-256 com rotação e detecção de reuso, validação de entrada, erros padronizados (RFC 7807 `ProblemDetail`), segredos apenas por variável de ambiente.

## Endpoints

> **Front-End:** o guia [`docs/INTEGRACAO-FRONTEND.md`](docs/INTEGRACAO-FRONTEND.md) traz o fluxo de autenticação, os CRUDs por tela e os arquivos prontos [`types.ts`](docs/frontend/types.ts) e [`api.ts`](docs/frontend/api.ts) (cliente Axios).

Todos sob `/api`, autenticados com `Authorization: Bearer <accessToken>` (exceto `/api/auth/**`). Documentação completa no Swagger.

| Recurso | Endpoints |
|---|---|
| Autenticação | `POST /auth/register`, `/auth/login`, `/auth/refresh`, `/auth/logout` |
| Usuário | `GET/PUT/DELETE /users/me`, `PUT /users/me/password` |
| Contas | `GET/POST /accounts`, `GET/PUT/DELETE /accounts/{id}` |
| Categorias | `GET/POST /categories?type=`, `GET/PUT/DELETE /categories/{id}` |
| Movimentações | `GET /transactions?from&to&type&accountId&categoryId&minAmount&maxAmount&recurring&search&page&size`, `POST`, `GET/PUT/DELETE /transactions/{id}` |
| Orçamentos | `GET /budgets?month=yyyy-MM`, `POST`, `GET/PUT/DELETE /budgets/{id}`, `POST /budgets/copy` |
| Metas | `GET /goals?status=`, `POST`, `GET/PUT/DELETE /goals/{id}`, `GET/POST /goals/{id}/contributions` |
| Diário de aportes | `GET /contribution-plans`, `PUT /contribution-plans/{yyyy-MM}` (o mês inteiro: total, anotação e a divisão) |
| Investimentos | `GET/POST /investments`, `GET /investments/summary`, `PUT/DELETE /investments/{id}` (só manuais) |
| Notícias de investimentos | `GET /investments/news?topic&page&size`, `GET/PUT /investments/news/alerts` |
| Open Finance | `GET /open-finance/status`, `POST /open-finance/connect-token`, `GET/POST /open-finance/connections`, `POST /open-finance/connections/{id}/sync`, `DELETE /open-finance/connections/{id}` |
| WhatsApp | `GET/DELETE /whatsapp`, `POST /whatsapp/link-code`, `PUT /whatsapp/default-account`, `GET/POST /whatsapp/webhook` (Meta) |
| Dashboard | `GET /dashboard?month=yyyy-MM` |
| Análises | `GET /analysis/summary`, `/evolution`, `/comparison`, `/anomalies`, `/recommendations`, `/budget-suggestions` |
| Assistente | `POST /assistant/chat`, `GET/DELETE /assistant/messages`, `GET /assistant/context` |
| Notificações | `GET /notifications`, `GET /notifications/unread-count`, `PATCH /notifications/{id}/read`, `PATCH /notifications/read-all`, `DELETE /notifications/{id}` |

Exemplo rápido:

```bash
curl -X POST localhost:8080/api/auth/register -H 'Content-Type: application/json' \
  -d '{"name":"Ana","email":"ana@email.com","password":"senha1234"}'
```

## Integração com a equipe de IA e Automações

### Assistente (`AI_WEBHOOK_URL`)

A cada mensagem, o Back-End faz `POST` no webhook configurado com:

```json
{
  "sessionId": "uuid-do-usuario",
  "message": "Quanto gastei com alimentação?",
  "history": [{ "role": "user", "content": "..." }, { "role": "assistant", "content": "..." }],
  "context": {
    "today": "2026-11-26", "currency": "BRL",
    "summary": { "income": 5000.00, "expense": 450.00, "expensesByCategory": [ ... ] },
    "comparison": { ... }, "accounts": [ ... ], "budgets": [ ... ], "goals": [ ... ],
    "anomalies": [ ... ], "recommendations": [ ... ],
    "investments": { "total": 10000.00, "hasTarget": true, "shares": [ ... ], "largest": { ... } }
  }
}
```

Resposta esperada: `{"reply": "texto", "suggestions": ["..."]}` (também aceita `{"output": "..."}`, padrão do AI Agent do n8n). Se o webhook não estiver configurado ou falhar, o **assistente local por regras** responde (saldo, gastos, receitas, orçamentos, metas, comparação, dicas e investimentos). Em investimentos, ele explica os assuntos no modo normal e no fácil, mostra a divisão da carteira e calcula o aporte pela divisão que a própria pessoa escolheu; não indica ativo nem divisão (Resolução CVM 19). Header `Authorization: Bearer $AI_API_KEY` é enviado quando configurado.

### Eventos para automação (`AUTOMATION_WEBHOOK_URL`)

Quando uma notificação é gerada, o Back-End envia:

```json
{ "event": "notification.created", "userId": "...", "occurredAt": "...",
  "data": { "notificationId": "...", "type": "BUDGET_EXCEEDED", "severity": "CRITICAL", "title": "...", "message": "..." } }
```

Headers: `X-Nummia-Event` e, se `AUTOMATION_WEBHOOK_SECRET` estiver definido, `X-Nummia-Signature: sha256=<HMAC-SHA256 do corpo>` para o n8n validar a origem.

### Notificações automáticas

| Tipo | Quando |
|---|---|
| `BUDGET_WARNING` / `BUDGET_EXCEEDED` | Ao lançar despesa que atinge o limite de alerta (padrão 80%) ou ultrapassa 100% do orçamento |
| `GOAL_NEAR` / `GOAL_COMPLETED` | Ao fazer aporte que leva a meta a 90% ou 100% |
| `RECURRING_EXPENSE` | Diariamente às 09h, para despesas recorrentes que vencem nos próximos 3 dias |
| `MONTHLY_SUMMARY` | Todo dia 1º às 08h, resumo do mês anterior |
| `B3_IMPORT_REMINDER` | Dia 5 às 09h, para quem usa a planilha da B3 e não importou nos últimos 20 dias (também por e-mail com `B3_IMPORT_REMINDER_EMAILS_ENABLED=true`) |

Cada evento gera no máximo uma notificação (deduplicação por chave de referência) e respeita a preferência `notificationsEnabled` do usuário.

## Próximos passos sugeridos

- Rate limiting no login e recuperação de senha por e-mail.
- Exportação dos dados do usuário (portabilidade - LGPD).
- Testes de integração com Testcontainers (PostgreSQL real) no CI.
- Controle de faturas de cartão, importação de extratos (OFX/CSV) e Open Finance.
