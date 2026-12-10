package com.devfalco.nummia.transaction.importer;

import com.devfalco.nummia.account.AccountService;
import com.devfalco.nummia.billing.PlanService;
import com.devfalco.nummia.category.Category;
import com.devfalco.nummia.category.CategoryRepository;
import com.devfalco.nummia.category.CategoryType;
import com.devfalco.nummia.common.Money;
import com.devfalco.nummia.common.exception.BusinessException;
import com.devfalco.nummia.transaction.Transaction;
import com.devfalco.nummia.transaction.TransactionRepository;
import com.devfalco.nummia.transaction.TransactionService;
import com.devfalco.nummia.transaction.TransactionType;
import com.devfalco.nummia.transaction.dto.TransactionRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Importação de extrato bancário: lê o arquivo, sugere categorias e grava o que o usuário confirmar. */
@Service
@RequiredArgsConstructor
public class StatementImportService {

    /** Tamanho máximo do arquivo de extrato. */
    public static final int MAX_FILE_BYTES = 2 * 1024 * 1024;

    private static final int HISTORY_SIZE = 2000;

    private final AccountService accounts;
    private final CategoryRepository categories;
    private final TransactionRepository transactions;
    private final TransactionService transactionService;
    private final PlanService plans;

    @Transactional(readOnly = true)
    public ImportPreviewResponse preview(UUID userId, UUID accountId, byte[] file) {
        accounts.get(userId, accountId);
        plans.checkCanImport(userId);
        if (file == null || file.length == 0) {
            throw new BusinessException("Envie o arquivo do extrato.");
        }
        if (file.length > MAX_FILE_BYTES) {
            throw new BusinessException("O arquivo passa de 2 MB. Exporte um período menor.");
        }
        StatementParser.Result parsed = StatementParser.parse(file);

        CategorySuggester suggester = new CategorySuggester(activeCategories(userId), categoryHistory(userId));
        DuplicateIndex duplicates = duplicates(userId, accountId, parsed.rows());

        List<ImportPreviewResponse.Item> items = parsed.rows().stream()
                .sorted(Comparator.comparing(StatementParser.Row::date).reversed())
                .map(row -> {
                    TransactionType type = row.amount().signum() > 0 ? TransactionType.INCOME : TransactionType.EXPENSE;
                    BigDecimal amount = Money.of(row.amount().abs());
                    CategoryType categoryType = type == TransactionType.INCOME ? CategoryType.INCOME : CategoryType.EXPENSE;
                    return new ImportPreviewResponse.Item(row.date(), row.description(), amount, type,
                            suggester.suggest(categoryType, row.description()),
                            duplicates.take(row.date(), type, amount));
                })
                .toList();
        return new ImportPreviewResponse(parsed.format().name(), items, parsed.skipped());
    }

    @Transactional
    public ImportResult importAll(UUID userId, ImportRequest request) {
        accounts.get(userId, request.accountId());
        plans.consumeImport(userId);
        List<TransactionRequest> requests = request.items().stream()
                .map(i -> {
                    if (i.type() == TransactionType.TRANSFER) {
                        throw new BusinessException("A importação aceita apenas receitas e despesas.");
                    }
                    return new TransactionRequest(i.type(), i.amount(), i.description(), i.date(),
                            request.accountId(), null, i.categoryId(), null, false, null);
                })
                .toList();
        return new ImportResult(transactionService.createAll(userId, requests));
    }

    private List<Category> activeCategories(UUID userId) {
        return categories.findByUserIdOrderByTypeAscNameAsc(userId).stream().filter(c -> !c.isArchived()).toList();
    }

    private Map<String, UUID> categoryHistory(UUID userId) {
        Map<String, UUID> history = new HashMap<>();
        for (Transaction t : transactions.findCategorized(userId, PageRequest.of(0, HISTORY_SIZE))) {
            if (t.getCategory().isArchived()) continue;
            history.putIfAbsent(CategorySuggester.historyKey(t.getCategory().getType(), t.getDescription()),
                    t.getCategory().getId());
        }
        return history;
    }

    private DuplicateIndex duplicates(UUID userId, UUID accountId, List<StatementParser.Row> rows) {
        LocalDate from = rows.stream().map(StatementParser.Row::date).min(LocalDate::compareTo).orElseThrow();
        LocalDate to = rows.stream().map(StatementParser.Row::date).max(LocalDate::compareTo).orElseThrow();
        DuplicateIndex index = new DuplicateIndex();
        transactions.findByAccountAndPeriod(userId, accountId, from, to)
                .forEach(t -> index.add(t.getDate(), t.getType(), Money.of(t.getAmount())));
        return index;
    }

    /** Conta quantas movimentações já existem por data, tipo e valor; cada uma "absorve" um lançamento do arquivo. */
    private static final class DuplicateIndex {
        private final Map<String, Integer> counts = new HashMap<>();

        private static String key(LocalDate date, TransactionType type, BigDecimal amount) {
            return date + "|" + type + "|" + amount.stripTrailingZeros().toPlainString();
        }

        void add(LocalDate date, TransactionType type, BigDecimal amount) {
            counts.merge(key(date, type, amount), 1, Integer::sum);
        }

        boolean take(LocalDate date, TransactionType type, BigDecimal amount) {
            String key = key(date, type, amount);
            int left = counts.getOrDefault(key, 0);
            if (left == 0) return false;
            counts.put(key, left - 1);
            return true;
        }
    }
}
