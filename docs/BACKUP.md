# Backup do banco

O workflow `.github/workflows/backup.yml` roda todo dia às 03:17 (horário de São Paulo).
Ele faz um `pg_dump` do schema `nummia` no Supabase, criptografa o arquivo com GPG (AES256)
e guarda o resultado como artefato da execução por 30 dias.

## Configurar (uma vez)

1. No Supabase, abra **Connect** e copie a string do **Session pooler** (porta 5432).
   O Transaction pooler (6543) não serve para `pg_dump`. Troque `[YOUR-PASSWORD]` pela senha
   do banco e acrescente `?sslmode=require` no fim.
2. Gere uma frase secreta longa, por exemplo com `openssl rand -base64 32`.
   **Guarde essa frase fora do GitHub** (gerenciador de senhas). Sem ela o backup não abre.
3. No GitHub: **Settings > Secrets and variables > Actions > New repository secret**:
   - `SUPABASE_DB_URL`: a string do passo 1
   - `BACKUP_PASSPHRASE`: a frase do passo 2
4. Em **Actions > Backup diário do banco > Run workflow**, rode uma vez e confira que
   aparece o artefato `nummia-AAAA-MM-DD_HHMM.dump.gpg`.

Sem os dois segredos o workflow falha, e o GitHub avisa por e-mail: nenhum backup foi feito.

## Restaurar

1. Baixe o artefato na página da execução (vem dentro de um `.zip`) e descompacte.
2. Descriptografe:
   ```bash
   gpg --decrypt --output nummia.dump nummia-AAAA-MM-DD_HHMM.dump.gpg
   ```
3. Restaure (cliente do Postgres 17 ou mais novo):
   ```bash
   # Em um banco novo/vazio:
   pg_restore --dbname "$DB_URL" --no-owner --no-privileges nummia.dump

   # Por cima do schema existente (apaga e recria os objetos do schema nummia):
   pg_restore --dbname "$DB_URL" --no-owner --no-privileges --clean --if-exists nummia.dump
   ```
4. Para restaurar só uma tabela: `pg_restore --list nummia.dump` mostra o conteúdo, e
   `--table=transactions` restaura só ela.

Antes de restaurar por cima da produção, pare o serviço no Render para a API não gravar
no meio da restauração.
