# Pesquisa "por que você usa o Nummia"

Uma pergunta curta e opcional, mostrada uma única vez no painel a partir de **1 dia depois do cadastro**.
A pessoa marca até 3 motivos (e pode escrever um "outro") e, se quiser, conta o que falta no Nummia.
Se fechar a janela, conta como dispensada e não aparece de novo.

As respostas ficam na tabela `usage_surveys` (uma linha por pessoa; apagada junto com a conta).

| Código       | Texto no app                                  |
|--------------|-----------------------------------------------|
| `ORGANIZAR`  | Organizar os gastos do dia a dia              |
| `DIVIDAS`    | Sair das dívidas                              |
| `ECONOMIZAR` | Guardar dinheiro ou juntar para uma meta      |
| `CARTAO`     | Controlar o cartão de crédito                 |
| `FAMILIA`    | Dividir as contas com a família ou o casal    |
| `PLANILHA`   | Largar a planilha ou o caderno                |
| `OUTRO_APP`  | Vim de outro aplicativo                       |
| `OUTRO`      | Outro motivo (texto em `other_reason`)        |

## Consultas (SQL Editor do Supabase)

Quantas pessoas responderam, dispensaram e ainda não viram:

```sql
select
  count(*) filter (where not s.dismissed)  as responderam,
  count(*) filter (where s.dismissed)      as dispensaram,
  (select count(*) from users) - count(*)  as sem_resposta
from usage_surveys s;
```

Motivos mais marcados (cada pessoa pode marcar até 3):

```sql
select motivo, count(*) as pessoas,
       round(100.0 * count(*) / (select count(*) from usage_surveys where not dismissed), 1) as pct
from usage_surveys, unnest(string_to_array(reasons, ',')) as motivo
where not dismissed
group by motivo
order by pessoas desc;
```

Motivos por canal de origem do cadastro (UTM em `users.signup_source`):

```sql
select coalesce(u.signup_source, '(direto)') as origem, motivo, count(*) as pessoas
from usage_surveys s
join users u on u.id = s.user_id,
     unnest(string_to_array(s.reasons, ',')) as motivo
where not s.dismissed
group by 1, 2
order by 1, 3 desc;
```

Textos livres ("outro motivo" e "o que falta"), mais recentes primeiro:

```sql
select s.created_at::date as dia, s.other_reason as outro_motivo, s.missing as o_que_falta
from usage_surveys s
where s.other_reason is not null or s.missing is not null
order by s.created_at desc;
```
