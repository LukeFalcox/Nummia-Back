package com.devfalco.nummia.transaction;

import com.devfalco.nummia.account.AccountType;
import com.devfalco.nummia.audit.AuditService;
import com.devfalco.nummia.transaction.dto.OwnMoneyRequest;
import com.devfalco.nummia.transaction.dto.OwnMoneySuggestion;
import com.devfalco.nummia.transaction.importer.OwnMoneyDetector;
import com.devfalco.nummia.user.User;
import com.devfalco.nummia.user.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Lançamentos já gravados que parecem dinheiro da própria pessoa (aplicação, resgate, transferência
 * para si). Só sugere: nada muda sem a pessoa confirmar.
 */
@Service
@RequiredArgsConstructor
public class OwnMoneyService {

    /** Os lançamentos mais recentes analisados de cada vez. */
    private static final int MAX_SCAN = 5000;

    private final TransactionRepository transactions;
    private final UserRepository users;
    private final AuditService audit;

    @Transactional(readOnly = true)
    public List<OwnMoneySuggestion> suggestions(UUID userId) {
        Map<UUID, OwnMoneyDetector> detectors = new HashMap<>();
        return transactions.findOwnMoneyUndecided(userId, PageRequest.of(0, MAX_SCAN)).stream()
                .filter(t -> t.getAccount().getType() != AccountType.CREDIT_CARD)
                .map(t -> {
                    var reason = detectors.computeIfAbsent(t.getPersonId() != null ? t.getPersonId() : userId,
                                    this::detectorFor)
                            .detect(t.getDescription(), t.getType() == TransactionType.EXPENSE);
                    return reason == null ? null : new OwnMoneySuggestion(t.getId(), t.getDate(), t.getDescription(),
                            t.getAmount(), t.getType(), t.getAccount().getName(), reason);
                })
                .filter(java.util.Objects::nonNull)
                .toList();
    }

    @Transactional
    public int mark(UUID userId, OwnMoneyRequest request) {
        List<Transaction> found = transactions.findAllById(request.ids()).stream()
                .filter(t -> t.getUserId().equals(userId) && t.getType() != TransactionType.TRANSFER).toList();
        found.forEach(t -> t.setOwnMoney(request.ownMoney()));
        audit.log(userId, "TRANSACTIONS_OWN_MONEY", "Transaction", null,
                found.size() + " movimentações: " + request.ownMoney());
        return found.size();
    }

    public OwnMoneyDetector detectorFor(UUID personId) {
        return new OwnMoneyDetector(users.findById(personId).map(User::getName).orElse(""));
    }
}
