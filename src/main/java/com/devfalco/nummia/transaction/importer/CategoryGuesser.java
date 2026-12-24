package com.devfalco.nummia.transaction.importer;

import com.devfalco.nummia.category.Category;
import com.devfalco.nummia.category.CategoryRepository;
import com.devfalco.nummia.category.CategoryType;
import com.devfalco.nummia.transaction.Transaction;
import com.devfalco.nummia.transaction.TransactionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Sugere a categoria de um lançamento avulso com as mesmas regras da importação de extrato. */
@Component
@RequiredArgsConstructor
public class CategoryGuesser {

    private static final int HISTORY_SIZE = 500;

    private final CategoryRepository categories;
    private final TransactionRepository transactions;

    /** Categoria sugerida, ou null se não houver nenhuma ativa do tipo. */
    public UUID guess(UUID userId, CategoryType type, String description) {
        List<Category> active = categories.findByUserIdOrderByTypeAscNameAsc(userId).stream()
                .filter(c -> !c.isArchived()).toList();
        Map<String, UUID> history = new HashMap<>();
        for (Transaction t : transactions.findCategorized(userId, PageRequest.of(0, HISTORY_SIZE))) {
            if (t.getCategory().isArchived()) continue;
            history.putIfAbsent(CategorySuggester.historyKey(t.getCategory().getType(), t.getDescription()),
                    t.getCategory().getId());
        }
        return new CategorySuggester(active, history).suggest(type, description);
    }
}
