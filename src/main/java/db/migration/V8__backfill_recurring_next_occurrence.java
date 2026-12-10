package db.migration;

import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Liga o lançamento automático nas movimentações que já estavam marcadas como recorrentes.
 * Para cada série (usuário, conta, tipo e descrição), só a mais recente vira a "cabeça" da série,
 * e só se for dos últimos 40 dias, para não criar meses antigos de uma vez.
 */
public class V8__backfill_recurring_next_occurrence extends BaseJavaMigration {

    private record Head(String id, LocalDate date) {
    }

    @Override
    public void migrate(Context context) throws Exception {
        LocalDate today = LocalDate.now(ZoneId.of("America/Sao_Paulo"));
        Map<String, Head> heads = new HashMap<>();
        try (PreparedStatement select = context.getConnection().prepareStatement("""
                select id, user_id, account_id, type, description, transaction_date
                from transactions where recurring = true""");
             ResultSet rs = select.executeQuery()) {
            while (rs.next()) {
                String key = rs.getString("user_id") + "|" + rs.getString("account_id") + "|" + rs.getString("type")
                        + "|" + rs.getString("description").trim().toLowerCase(Locale.ROOT);
                Head candidate = new Head(rs.getString("id"), rs.getDate("transaction_date").toLocalDate());
                heads.merge(key, candidate, (a, b) -> b.date().isAfter(a.date()) ? b : a);
            }
        }
        try (PreparedStatement update = context.getConnection().prepareStatement(
                "update transactions set next_occurrence = ?, recurrence_day = ? where id = ?")) {
            for (Head head : heads.values()) {
                if (head.date().isBefore(today.minusDays(40))) continue;
                int day = head.date().getDayOfMonth();
                update.setDate(1, Date.valueOf(com.devfalco.nummia.transaction.Recurrence.next(head.date(), day)));
                update.setInt(2, day);
                update.setObject(3, java.util.UUID.fromString(head.id()));
                update.addBatch();
            }
            update.executeBatch();
        }
    }
}
