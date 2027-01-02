package com.devfalco.nummia.transaction.importer;

import com.devfalco.nummia.account.AccountRepository;
import com.devfalco.nummia.account.AccountService;
import com.devfalco.nummia.account.AccountType;
import com.devfalco.nummia.account.FinancialAccount;
import com.devfalco.nummia.bill.BillRepository;
import com.devfalco.nummia.category.CategoryType;
import com.devfalco.nummia.household.HouseholdPeople;
import com.devfalco.nummia.investment.pluggy.PluggyClient;
import com.devfalco.nummia.transaction.OwnMoneyService;
import com.devfalco.nummia.transaction.Transaction;
import com.devfalco.nummia.transaction.TransactionRepository;
import com.devfalco.nummia.transaction.TransactionService;
import com.devfalco.nummia.transaction.TransactionType;
import com.devfalco.nummia.transaction.dto.TransactionRequest;
import com.devfalco.nummia.transaction.importer.BankFeedDtos.SyncResult;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Grava no Nummia os lançamentos lidos de uma conta conectada, com as mesmas regras da importação de
 * arquivo: não repete o que já existe, pagamento de fatura vira transferência e dinheiro próprio não
 * conta como receita nem despesa.
 */
@Component
@RequiredArgsConstructor
class BankFeedImporter {

    /** Entre contas da própria pessoa, o dinheiro pode cair no outro dia útil. */
    private static final int OWN_TRANSFER_DAYS = 3;
    /** No Pix no crédito, a fatura traz o valor com a taxa. */
    private static final BigDecimal MAX_PIX_FEE = new BigDecimal("1.10");
    /** Troca de fatura para o rotativo: um crédito e um débito iguais, sem compra nenhuma. */
    private static final Pattern REVOLVING = Pattern.compile("\\b(credito de rotativo|saldo em rotativo)\\b");
    private static final Pattern TED = Pattern.compile("\\bted\\b");

    private final BankFeedRepository feeds;
    private final BankFeedEntryRepository entries;
    private final AccountRepository accounts;
    private final TransactionRepository transactions;
    private final TransactionService transactionService;
    private final StatementImportService statements;
    private final OwnMoneyService ownMoney;
    private final HouseholdPeople people;
    private final BillRepository bills;
    private final AccountService accountService;

    /**
     * @param from primeiro dia pedido à Pluggy
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public SyncResult run(UUID feedId, PluggyClient.Account remote, List<PluggyClient.Transaction> remoteRows,
                          LocalDate from, LocalDate today) {
        BankFeed feed = feeds.findById(feedId).orElse(null);
        if (feed == null || !feed.isActive()) return SyncResult.NONE;
        FinancialAccount account = accounts.findByIdAndUserId(feed.getAccountId(), feed.getUserId()).orElse(null);
        if (account == null) return SyncResult.NONE;
        boolean card = account.getType() == AccountType.CREDIT_CARD;

        List<BankFeedRow> rows = remoteRows.stream()
                .map(t -> BankFeedRow.from(t, remote.currencyCode())).filter(Objects::nonNull)
                .filter(r -> !r.date().isBefore(from) && !r.date().isAfter(today))
                // Na conta, pendente é agendamento ou bloqueio. No cartão, é toda a fatura aberta.
                .filter(r -> card || !r.pending())
                .sorted(Comparator.comparing(BankFeedRow::date).thenComparing(BankFeedRow::id))
                .toList();
        Map<String, BankFeedEntry> known = entries.findByFeedId(feedId).stream()
                .collect(Collectors.toMap(BankFeedEntry::getExternalId, e -> e));

        List<BankFeedRow> fresh = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (BankFeedRow r : rows) {
            if (!seen.add(r.id())) continue;
            BankFeedEntry e = known.get(r.id());
            if (e == null) fresh.add(r);
            else refresh(e, r);
        }
        if (!rows.isEmpty()) {
            // A Pluggy apaga e recria um lançamento que mudou demais, e troca todos os ids quando a
            // autorização é refeita: o que sumiu e voltou com outro id é o mesmo.
            relink(fresh, vanished(known, seen, from, today));
        }

        SyncResult result = fresh.isEmpty() ? SyncResult.NONE : importFresh(feed, account, fresh, today, known.values());
        feed.setLastSyncedAt(Instant.now());
        return result;
    }

    private void refresh(BankFeedEntry e, BankFeedRow r) {
        if (e.getAmount().compareTo(r.amount()) != 0) {
            // Compra em dólar: o valor em reais só fica certo quando a fatura fecha.
            Transaction t = created(e);
            if (t != null && t.getAmount().compareTo(e.getAmount().abs()) == 0
                    && t.getType() == (r.amount().signum() > 0 ? TransactionType.INCOME : TransactionType.EXPENSE)) {
                t.setAmount(r.amount().abs());
            }
            e.setAmount(r.amount());
        }
        e.setPending(r.pending());
        e.setDate(r.date());
    }

    private static List<BankFeedEntry> vanished(Map<String, BankFeedEntry> known, Set<String> seen, LocalDate from,
                                                LocalDate today) {
        return new ArrayList<>(known.values().stream().filter(e -> !seen.contains(e.getExternalId())
                && e.getDate().isAfter(from) && !e.getDate().isAfter(today)).toList());
    }

    private void relink(List<BankFeedRow> fresh, List<BankFeedEntry> vanished) {
        for (var it = fresh.iterator(); it.hasNext(); ) {
            BankFeedRow r = it.next();
            BankFeedEntry same = vanished.stream()
                    .filter(e -> e.getAmount().compareTo(r.amount()) == 0 && days(e.getDate(), r.date()) <= 3)
                    .min(Comparator.comparingLong(e -> days(e.getDate(), r.date()))).orElse(null);
            if (same == null) continue;
            vanished.remove(same);
            same.setExternalId(r.id());
            same.setPending(r.pending());
            same.setDate(r.date());
            it.remove();
        }
        // Compra da fatura aberta que não se confirmou.
        for (BankFeedEntry e : vanished) {
            if (!e.isPending()) continue;
            Transaction t = created(e);
            if (t != null && t.getAmount().compareTo(e.getAmount().abs()) == 0) transactions.delete(t);
            entries.delete(e);
        }
    }

    private Transaction created(BankFeedEntry e) {
        return e.getOrigin() != BankFeedEntry.Origin.CREATED || e.getTransactionId() == null ? null
                : transactions.findById(e.getTransactionId()).orElse(null);
    }

    private SyncResult importFresh(BankFeed feed, FinancialAccount account, List<BankFeedRow> fresh, LocalDate today,
                                   Iterable<BankFeedEntry> known) {
        UUID userId = feed.getUserId();
        boolean card = account.getType() == AccountType.CREDIT_CARD;
        LocalDate first = fresh.getFirst().date().minusDays(BankFeedMatcher.PAYMENT_DAYS + 2);
        LocalDate last = fresh.getLast().date().plusDays(BankFeedMatcher.PAYMENT_DAYS + 2);

        CardPaymentDetector payments = new CardPaymentDetector(account,
                accounts.findByUserIdAndArchivedFalseOrderByNameAsc(userId),
                transactions.findTransfers(userId, account.getId(), today.minusYears(1), today));
        Set<String> paymentIds = fresh.stream().filter(r -> payments.isPayment(r.asRow())).map(BankFeedRow::id)
                .collect(Collectors.toSet());

        Set<UUID> claimed = new HashSet<>();
        known.forEach(e -> claimed.add(e.getTransactionId()));
        Map<UUID, Transaction> existing = new HashMap<>();
        transactions.findByAccountAndPeriod(userId, account.getId(), first, last).forEach(t -> existing.put(t.getId(), t));
        transactions.findTransfers(userId, account.getId(), first, last).forEach(t -> existing.put(t.getId(), t));
        Map<String, Transaction> matches = new BankFeedMatcher(account.getId(), existing.values().stream()
                .filter(t -> !claimed.contains(t.getId()))
                .sorted(Comparator.comparing(Transaction::getDate).thenComparing(Transaction::getCreatedAt)).toList(),
                bills.findCreatedTransactionIds(userId, first, last))
                .match(fresh, paymentIds);

        OwnMoneyDetector own = ownMoney.detectorFor(account.getPersonId() != null ? account.getPersonId() : userId);
        List<Transaction> pixCredits = card ? new ArrayList<>(pixCredits(userId, account, first, last)) : List.of();
        CategorySuggester suggester = statements.suggesterFor(userId);
        UUID sibling = sibling(feed);

        List<BankFeedRow> toCreate = new ArrayList<>();
        List<TransactionRequest> requests = new ArrayList<>();
        int matched = 0, converted = 0;
        // O pagamento da fatura já contado do lado da conta não conta de novo do lado do cartão.
        Set<UUID> alreadyCounted = matches.isEmpty() ? Set.of() : entries.usedByOthers(feed.getId(),
                matches.values().stream().map(Transaction::getId).toList()).stream()
                .map(BankFeedEntry::getTransactionId).collect(Collectors.toSet());
        for (BankFeedRow r : fresh) {
            Transaction match = matches.get(r.id());
            if (match != null) {
                save(feed, r, match, BankFeedEntry.Origin.MATCHED, null);
                if (!alreadyCounted.contains(match.getId())) matched++;
                continue;
            }
            boolean payment = paymentIds.contains(r.id());
            if (payment && card) {
                Transaction expense = invoicePayment(userId, r);
                if (expense != null) {
                    UUID category = expense.getCategory() == null ? null : expense.getCategory().getId();
                    expense.setType(TransactionType.TRANSFER);
                    expense.setDestinationAccount(account);
                    expense.setCategory(null);
                    expense.setOwnMoney(null);
                    save(feed, r, expense, BankFeedEntry.Origin.CONVERTED, category);
                    converted++;
                    continue;
                }
            }
            toCreate.add(r);
            requests.add(request(feed, account, r, payment, payment ? counterpart(payments, sibling, r) : null, own,
                    pixCredits, suggester));
        }
        if (!requests.isEmpty()) {
            List<Transaction> saved = transactionService.createAll(userId, people.asRequest(userId, account.getPersonId()),
                    requests, today.withDayOfMonth(1));
            transactions.flush();
            for (int i = 0; i < saved.size(); i++) {
                save(feed, toCreate.get(i), saved.get(i), BankFeedEntry.Origin.CREATED, null);
            }
        }
        return new SyncResult(requests.size(), matched, converted);
    }

    private TransactionRequest request(BankFeed feed, FinancialAccount account, BankFeedRow r, boolean payment,
                                       UUID otherAccount, OwnMoneyDetector own, List<Transaction> pixCredits,
                                       CategorySuggester suggester) {
        boolean in = r.amount().signum() > 0;
        BigDecimal amount = r.amount().abs();
        if (otherAccount != null) {
            return new TransactionRequest(TransactionType.TRANSFER, amount, r.description(), r.date(),
                    in ? otherAccount : account.getId(), in ? account.getId() : otherAccount,
                    null, null, false, null, null, null);
        }
        // Pagamento de fatura sem saber de que conta saiu: não é receita nem despesa mesmo assim.
        boolean mine = payment || isOwnMoney(feed.getUserId(), account, r, own, pixCredits);
        UUID category = suggester.suggest(in ? CategoryType.INCOME : CategoryType.EXPENSE, r.description(),
                r.merchant(), r.categoryHint());
        return new TransactionRequest(in ? TransactionType.INCOME : TransactionType.EXPENSE, amount, r.description(),
                r.date(), account.getId(), null, category, null, false, null, null, mine ? Boolean.TRUE : null);
    }

    private boolean isOwnMoney(UUID userId, FinancialAccount account, BankFeedRow r, OwnMoneyDetector own,
                               List<Transaction> pixCredits) {
        boolean out = r.amount().signum() < 0;
        if (account.getType() == AccountType.CREDIT_CARD) {
            return REVOLVING.matcher(StatementParser.normalize(r.description())).find() || out && takePixCredit(r, pixCredits);
        }
        boolean otherSide = markOtherSide(userId, account, r, out);
        if (own.detect(r.description(), out) != null || r.samePerson()) return true;
        // Aplicações e resgates. Rendimentos e dividendos (0306) são receita.
        if (r.hasCategory("03") && !r.hasCategory("0306") && !r.hasCategory("0307")) return true;
        if (r.hasCategory("04") && !OwnMoneyDetector.isCompany(r.description())) return true;
        // Corretora só recebe TED de conta do próprio cliente.
        return otherSide || !out && account.getType() == AccountType.INVESTMENT
                && TED.matcher(StatementParser.normalize(r.description())).find();
    }

    /** O mesmo valor saiu de uma conta e entrou em outra da mesma pessoa: nenhum dos lados conta. */
    private boolean markOtherSide(UUID userId, FinancialAccount account, BankFeedRow r, boolean out) {
        if (!OwnMoneyDetector.isTransfer(r.description())) return false;
        Transaction other = transactions.findByAmountAndPeriod(userId, out ? TransactionType.INCOME : TransactionType.EXPENSE,
                        r.amount().abs(), r.date().minusDays(OWN_TRANSFER_DAYS), r.date().plusDays(OWN_TRANSFER_DAYS)).stream()
                .filter(t -> !t.getAccount().getId().equals(account.getId())
                        && t.getAccount().getType() != AccountType.CREDIT_CARD
                        && Objects.equals(t.getAccount().getPersonId(), account.getPersonId())
                        && !Boolean.FALSE.equals(t.getOwnMoney()) && OwnMoneyDetector.isTransfer(t.getDescription()))
                .min(Comparator.comparingLong(t -> days(t.getDate(), r.date()))).orElse(null);
        if (other == null) return false;
        other.setOwnMoney(true);
        return true;
    }

    /** Dinheiro que o cartão pôs na conta para um Pix no crédito. O gasto já é o Pix. */
    private List<Transaction> pixCredits(UUID userId, FinancialAccount card, LocalDate from, LocalDate to) {
        return accounts.findByUserIdAndArchivedFalseOrderByNameAsc(userId).stream()
                .filter(a -> a.getType() != AccountType.CREDIT_CARD && Objects.equals(a.getPersonId(), card.getPersonId()))
                .flatMap(a -> transactions.findByAccountAndPeriod(userId, a.getId(), from, to).stream())
                .filter(t -> t.getType() == TransactionType.INCOME && OwnMoneyDetector.isCardCredit(t.getDescription()))
                .toList();
    }

    private static boolean takePixCredit(BankFeedRow r, List<Transaction> credits) {
        BigDecimal amount = r.amount().abs();
        Transaction match = credits.stream()
                .filter(t -> days(t.getDate(), r.date()) <= 1 && amount.compareTo(t.getAmount()) >= 0
                        && amount.compareTo(t.getAmount().multiply(MAX_PIX_FEE)) <= 0)
                .min(Comparator.comparing(t -> amount.subtract(t.getAmount()))).orElse(null);
        return match != null && credits.remove(match);
    }

    /** Antes de o cartão estar no Nummia, o pagamento da fatura foi lançado como despesa. */
    private Transaction invoicePayment(UUID userId, BankFeedRow r) {
        return transactions.findByAmountAndPeriod(userId, TransactionType.EXPENSE, r.amount().abs(),
                        r.date().minusDays(BankFeedMatcher.PAYMENT_DAYS), r.date().plusDays(BankFeedMatcher.PAYMENT_DAYS)).stream()
                .filter(t -> t.getAccount().getType() != AccountType.CREDIT_CARD && t.getInstallmentGroup() == null
                        && !t.isRecurring() && CardPaymentDetector.isInvoicePayment(t.getDescription()))
                .min(Comparator.comparingLong(t -> days(t.getDate(), r.date()))).orElse(null);
    }

    private static UUID counterpart(CardPaymentDetector payments, UUID sibling, BankFeedRow r) {
        return sibling != null ? sibling : payments.counterpart(r.asRow());
    }

    /** Banco e cartão da mesma conexão: a fatura é paga de um para o outro. */
    private UUID sibling(BankFeed feed) {
        List<BankFeed> others = feeds.findByConnectionId(feed.getConnectionId()).stream()
                .filter(f -> f.isActive() && f.getKind() != feed.getKind()).toList();
        return others.size() == 1 ? others.getFirst().getAccountId() : null;
    }

    private void save(BankFeed feed, BankFeedRow r, Transaction t, BankFeedEntry.Origin origin, UUID previousCategory) {
        BankFeedEntry e = new BankFeedEntry();
        e.setFeedId(feed.getId());
        e.setExternalId(r.id());
        e.setTransactionId(t.getId());
        e.setDate(r.date());
        e.setAmount(r.amount());
        e.setPending(r.pending());
        e.setOrigin(origin);
        e.setPreviousCategoryId(previousCategory);
        entries.save(e);
    }

    /**
     * Faz o saldo da conta no Nummia ser o do banco, acertando o saldo inicial. O que falta ou sobra no
     * histórico (um mês não importado, um saldo inicial chutado) deixa de aparecer no saldo. Lançamentos com
     * data depois do último que o banco mandou continuam contando por cima.
     *
     * @param newAccount a conta do Nummia acabou de ser criada
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void matchBalance(UUID feedId, PluggyClient.Account remote, List<PluggyClient.Transaction> remoteRows,
                             LocalDate today, boolean newAccount) {
        BankFeed feed = feeds.findById(feedId).orElse(null);
        if (feed == null || !feed.isActive()) return;
        FinancialAccount account = accounts.findByIdAndUserId(feed.getAccountId(), feed.getUserId()).orElse(null);
        if (account == null) return;
        boolean card = account.getType() == AccountType.CREDIT_CARD;
        List<BankFeedRow> all = remoteRows.stream().map(t -> BankFeedRow.from(t, remote.currencyCode()))
                .filter(Objects::nonNull).toList();
        LocalDate last = all.stream().filter(r -> !r.date().isAfter(today) && (card || !r.pending()))
                .map(BankFeedRow::date).max(Comparator.naturalOrder()).orElse(newAccount ? today : null);
        BigDecimal target = card ? cardBalance(remote, all, today, newAccount) : remote.balance();
        if (last == null || target == null) return;
        BigDecimal difference = target.subtract(accountService.balanceAt(account, last));
        account.setInitialBalance(account.getInitialBalance().add(difference)
                .setScale(2, java.math.RoundingMode.HALF_UP));
    }

    /**
     * O que se deve no cartão hoje: o limite usado menos as parcelas que ainda vão cair. Sem os limites, só dá
     * para estimar pelas compras da fatura aberta, e isso só vale para um cartão que acabou de ser criado.
     */
    private static BigDecimal cardBalance(PluggyClient.Account remote, List<BankFeedRow> rows, LocalDate today,
                                          boolean newAccount) {
        PluggyClient.CreditData credit = remote.creditData();
        if (credit != null && credit.creditLimit() != null && credit.availableCreditLimit() != null) {
            BigDecimal later = rows.stream().filter(r -> r.date().isAfter(today)).map(BankFeedRow::amount)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            return credit.availableCreditLimit().subtract(credit.creditLimit()).subtract(later);
        }
        return !newAccount ? null : rows.stream()
                .filter(r -> r.pending() && r.amount().signum() < 0 && !r.date().isAfter(today))
                .map(BankFeedRow::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static long days(LocalDate a, LocalDate b) {
        return Math.abs(ChronoUnit.DAYS.between(a, b));
    }
}
