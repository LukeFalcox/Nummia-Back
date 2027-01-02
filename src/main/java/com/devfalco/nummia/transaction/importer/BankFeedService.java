package com.devfalco.nummia.transaction.importer;

import com.devfalco.nummia.account.AccountRepository;
import com.devfalco.nummia.account.AccountService;
import com.devfalco.nummia.account.AccountType;
import com.devfalco.nummia.account.FinancialAccount;
import com.devfalco.nummia.account.dto.AccountRequest;
import com.devfalco.nummia.audit.AuditService;
import com.devfalco.nummia.category.CategoryRepository;
import com.devfalco.nummia.common.exception.BusinessException;
import com.devfalco.nummia.common.exception.NotFoundException;
import com.devfalco.nummia.investment.OpenFinanceConnection;
import com.devfalco.nummia.investment.OpenFinanceConnectionRepository;
import com.devfalco.nummia.investment.OpenFinanceService;
import com.devfalco.nummia.investment.pluggy.PluggyClient;
import com.devfalco.nummia.transaction.Transaction;
import com.devfalco.nummia.transaction.TransactionRepository;
import com.devfalco.nummia.transaction.TransactionType;
import com.devfalco.nummia.transaction.importer.BankFeedDtos.ActivateRequest;
import com.devfalco.nummia.transaction.importer.BankFeedDtos.Duplicate;
import com.devfalco.nummia.transaction.importer.BankFeedDtos.FeedResponse;
import com.devfalco.nummia.transaction.importer.BankFeedDtos.Suggestion;
import com.devfalco.nummia.transaction.importer.BankFeedDtos.SyncResult;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Extrato automático: traz sozinho os lançamentos das contas e cartões conectados pelo MeuPluggy. Só
 * vale para a conta de uso pessoal ({@link OpenFinanceService#personal}). A pessoa escolhe em que conta
 * do Nummia cada uma cai; {@link BankFeedImporter} grava. As chamadas à Pluggy ficam fora das
 * transações do banco.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BankFeedService {

    private static final ZoneId SAO_PAULO = ZoneId.of("America/Sao_Paulo");
    /** A Pluggy guarda 12 meses. */
    private static final int MAX_MONTHS = 12;
    /** Relê os últimos dias: a compra de uma fatura aberta muda até a fatura fechar. */
    private static final int REREAD_DAYS = 60;
    /** Ao ligar numa conta que já tem lançamentos, volta alguns dias para emendar com o que já existe. */
    private static final int OVERLAP_DAYS = 5;
    /** Para reconhecer a conta que já tem o extrato importado. */
    private static final int COMPARE_DAYS = 90;
    private static final int MIN_SAME = 3;

    private static final Pattern BROKER = Pattern.compile(
            "\\b(xp|rico|clear|btg|nuinvest|agora|genial|toro|avenue|warren|orama|corretora|ctvm|dtvm|investimentos)\\b");

    private final BankFeedRepository feeds;
    private final BankFeedEntryRepository entries;
    private final BankFeedImporter importer;
    private final OpenFinanceConnectionRepository connections;
    private final OpenFinanceService openFinance;
    private final PluggyClient pluggy;
    private final AccountRepository accounts;
    private final AccountService accountService;
    private final TransactionRepository transactions;
    private final CategoryRepository categories;
    private final AuditService audit;
    private final TransactionTemplate tx;

    /** Contas e cartões das conexões. Vazio para quem não usa o MeuPluggy. */
    public List<FeedResponse> list(UUID userId) {
        if (!available(userId)) return List.of();
        for (OpenFinanceConnection c : connections.findByUserIdOrderByCreatedAtAsc(userId)) {
            if (feeds.findByConnectionId(c.getId()).isEmpty()) {
                try {
                    discover(c);
                } catch (BusinessException e) {
                    log.warn("Não foi possível listar as contas da conexão {}: {}", c.getId(), e.getMessage());
                }
            }
        }
        return describe(userId, true);
    }

    /** Liga as contas escolhidas e já traz os lançamentos. */
    public SyncResult activate(UUID userId, ActivateRequest request) {
        checkAvailable(userId);
        Map<UUID, Suggestion> suggestions = new HashMap<>();
        describe(userId, false).forEach(f -> suggestions.put(f.id(), f.suggestion()));
        LocalDate oldest = today().minusMonths(MAX_MONTHS);

        List<Activation> chosen = new ArrayList<>();
        Set<UUID> targets = new HashSet<>();
        feeds.findByUserIdOrderByCreatedAtAsc(userId).stream().filter(BankFeed::isActive)
                .forEach(f -> targets.add(f.getAccountId()));
        for (var choice : request.feeds()) {
            BankFeed feed = owned(userId, choice.feedId());
            if (feed.isActive()) throw new BusinessException("%s já está ligada.".formatted(feed.getName()));
            boolean card = feed.getKind() == BankFeed.Kind.CREDIT;
            if (choice.accountId() != null) {
                FinancialAccount account = accountService.get(userId, choice.accountId());
                if ((account.getType() == AccountType.CREDIT_CARD) != card) {
                    throw new BusinessException(card ? "Escolha um cartão de crédito para receber a fatura."
                            : "Escolha uma conta que não seja cartão de crédito.");
                }
                if (!targets.add(account.getId())) {
                    throw new BusinessException("A conta %s já recebe outro extrato.".formatted(account.getName()));
                }
            }
            Suggestion s = suggestions.get(feed.getId());
            Same same = checkNotElsewhere(userId, feed, choice.accountId());
            LocalDate start = choice.startDate() != null ? choice.startDate()
                    : same != null ? same.start()
                    : choice.accountId() != null ? startFor(userId, choice.accountId()) : oldest;
            if (start.isAfter(today())) throw new BusinessException("A data inicial não pode ser no futuro.");
            chosen.add(new Activation(feed, choice.accountId(), start.isBefore(oldest) ? oldest : start, s));
        }
        // As contas antes dos cartões: o pagamento da fatura sai da conta e o cartão o reconhece.
        chosen.sort(Comparator.comparing(a -> a.feed().getKind()));

        // Tudo o que depende da Pluggy vem antes de gravar qualquer coisa.
        Map<UUID, PluggyClient.Account> remoteAccounts = new HashMap<>();
        Map<UUID, List<PluggyClient.Transaction>> remote = new HashMap<>();
        for (Activation a : chosen) {
            remoteAccounts.put(a.feed().getId(), remoteAccount(a.feed()));
            remote.put(a.feed().getId(), pluggy.listTransactions(a.feed().getExternalId(), a.start()));
        }
        return tx.execute(s -> {
            for (Activation a : chosen) {
                UUID accountId = a.accountId() != null ? a.accountId()
                        : createAccount(userId, a.suggestion(), remoteAccounts.get(a.feed().getId()));
                BankFeed f = owned(userId, a.feed().getId());
                f.setAccountId(accountId);
                f.setStartDate(a.start());
                feeds.saveAndFlush(f);
            }
            SyncResult total = SyncResult.NONE;
            for (Activation a : chosen) {
                PluggyClient.Account account = remoteAccounts.get(a.feed().getId());
                total = total.plus(importer.run(a.feed().getId(), account, remote.get(a.feed().getId()), a.start(),
                        today()));
            }
            // Depois de todas: o cartão pode mudar o pagamento que saiu da conta.
            for (Activation a : chosen) {
                importer.matchBalance(a.feed().getId(), remoteAccounts.get(a.feed().getId()),
                        remote.get(a.feed().getId()), today(), a.accountId() == null);
            }
            audit.log(userId, "BANK_FEEDS_ENABLED", "BankFeed", null, chosen.size() + " contas");
            return total;
        });
    }

    /** Escolher outra conta para um extrato que já foi importado deixaria tudo em dobro. */
    private Same checkNotElsewhere(UUID userId, BankFeed feed, UUID chosen) {
        // As arquivadas também: os lançamentos delas continuam nas receitas e despesas.
        List<FinancialAccount> candidates = accounts.findByUserIdOrderByNameAsc(userId).stream()
                .filter(a -> (a.getType() == AccountType.CREDIT_CARD) == (feed.getKind() == BankFeed.Kind.CREDIT)).toList();
        Same has = sameTransactions(userId, feed, candidates);
        if (has != null && !has.account().getId().equals(chosen)) {
            if (has.account().isArchived()) {
                throw new BusinessException("Este extrato já está na conta arquivada “%s”. Desarquive essa conta e escolha-a em “Lançar em” para nada entrar em dobro."
                        .formatted(has.account().getName()));
            }
            throw new BusinessException("Este extrato já está na conta “%s”. Escolha essa conta em “Lançar em” para nada entrar em dobro."
                    .formatted(has.account().getName()));
        }
        return has;
    }

    /** A conta (sem extrato automático) que já tinha os lançamentos que este extrato criou de novo. */
    private Optional<FinancialAccount> duplicate(BankFeed f, List<FinancialAccount> mine, Set<UUID> taken) {
        LocalDate today = today(), from = today.minusDays(COMPARE_DAYS);
        List<Transaction> created = transactions.findAllById(entries.findByFeedId(f.getId()).stream()
                        .filter(e -> e.getOrigin() == BankFeedEntry.Origin.CREATED && e.getTransactionId() != null
                                && !e.getDate().isBefore(from))
                        .map(BankFeedEntry::getTransactionId).toList()).stream()
                .filter(t -> t.getType() != TransactionType.TRANSFER).toList();
        if (created.size() < MIN_SAME) return Optional.empty();
        boolean card = f.getKind() == BankFeed.Kind.CREDIT;
        for (FinancialAccount a : mine) {
            if (taken.contains(a.getId()) || (a.getType() == AccountType.CREDIT_CARD) != card) continue;
            List<Transaction> others = transactions.findByAccountAndPeriod(f.getUserId(), a.getId(), from, today);
            if (others.size() < MIN_SAME) continue;
            LocalDate first = others.stream().map(Transaction::getDate).min(Comparator.naturalOrder()).orElseThrow();
            LocalDate last = others.stream().map(Transaction::getDate).max(Comparator.naturalOrder()).orElseThrow();
            List<String> free = others.stream().map(BankFeedService::key).collect(Collectors.toCollection(ArrayList::new));
            List<Transaction> covered = created.stream()
                    .filter(t -> !t.getDate().isBefore(first) && !t.getDate().isAfter(last)).toList();
            long same = covered.stream().filter(t -> free.remove(key(t))).count();
            if (same >= MIN_SAME && same * 2 >= covered.size()) return Optional.of(a);
        }
        return Optional.empty();
    }

    private static String key(Transaction t) {
        return t.getDate() + " " + t.getType() + " " + t.getAmount().setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * Junta o extrato repetido na conta que já tinha os lançamentos: desfaz o que ele criou, junto com o
     * cartão da mesma conexão (o pagamento da fatura liga os dois), e liga tudo de novo no lugar certo.
     * Numa transação só: se algo falhar, fica como estava.
     */
    public SyncResult merge(UUID userId, UUID feedId) {
        checkAvailable(userId);
        return tx.execute(s -> {
            BankFeed feed = owned(userId, feedId);
            Set<UUID> taken = feeds.findByUserIdOrderByCreatedAtAsc(userId).stream().map(BankFeed::getAccountId)
                    .filter(Objects::nonNull).collect(Collectors.toSet());
            FinancialAccount target = !feed.isActive() ? null
                    : duplicate(feed, accounts.findByUserIdOrderByNameAsc(userId), taken).orElse(null);
            if (target == null) throw new BusinessException("Este extrato não está repetido em outra conta.");
            target.setArchived(false);
            UUID left = feed.getAccountId();
            List<ActivateRequest.Choice> again = feeds.findByConnectionId(feed.getConnectionId()).stream()
                    .filter(f -> f.isActive() && (f.getId().equals(feedId) || f.getKind() != feed.getKind()))
                    .map(f -> new ActivateRequest.Choice(f.getId(),
                            f.getId().equals(feedId) ? target.getId() : f.getAccountId(), f.getStartDate())).toList();
            again.forEach(c -> deactivate(userId, c.feedId(), true));
            feeds.flush();
            SyncResult result = activate(userId, new ActivateRequest(again));
            transactions.flush();
            if (!transactions.existsByAccountIdOrDestinationAccountId(left, left)) {
                accounts.findByIdAndUserId(left, userId).ifPresent(a -> a.setArchived(true));
            }
            return result;
        });
    }

    private record Activation(BankFeed feed, UUID accountId, LocalDate start, Suggestion suggestion) {
    }

    /** Traz agora os lançamentos de todas as contas ligadas. */
    public SyncResult syncAll(UUID userId) {
        checkAvailable(userId);
        SyncResult total = SyncResult.NONE;
        for (OpenFinanceConnection c : connections.findByUserIdOrderByCreatedAtAsc(userId)) {
            total = total.plus(syncConnection(c.getId()));
        }
        return total;
    }

    public SyncResult syncConnection(UUID connectionId) {
        OpenFinanceConnection c = connections.findById(connectionId).orElse(null);
        if (c == null || !available(c.getUserId())) return SyncResult.NONE;
        Map<String, PluggyClient.Account> remote = discover(c);
        SyncResult total = SyncResult.NONE;
        List<BankFeed> active = feeds.findByConnectionId(connectionId).stream().filter(BankFeed::isActive)
                .sorted(Comparator.comparing(BankFeed::getKind)).toList();
        Map<UUID, List<PluggyClient.Transaction>> read = new LinkedHashMap<>();
        for (BankFeed f : active) {
            PluggyClient.Account account = remote.get(f.getExternalId());
            if (account == null) continue; // autorização vencida ou conta encerrada
            LocalDate from = today().minusDays(REREAD_DAYS);
            if (f.getLastSyncedAt() == null) {
                from = f.getStartDate();
            } else {
                LocalDate last = f.getLastSyncedAt().atZone(SAO_PAULO).toLocalDate().minusDays(10);
                if (last.isBefore(from)) from = last;
            }
            if (f.getStartDate() != null && from.isBefore(f.getStartDate())) from = f.getStartDate();
            LocalDate start = from;
            List<PluggyClient.Transaction> rows = pluggy.listTransactions(f.getExternalId(), start);
            total = total.plus(tx.execute(s -> importer.run(f.getId(), account, rows, start, today())));
            read.put(f.getId(), rows);
        }
        tx.executeWithoutResult(s -> active.stream().filter(f -> read.containsKey(f.getId())).forEach(f ->
                importer.matchBalance(f.getId(), remote.get(f.getExternalId()), read.get(f.getId()), today(), false)));
        return total;
    }

    /**
     * Desliga o extrato automático de uma conta.
     *
     * @param removeTransactions apaga também o que ele criou e desfaz o que ele mudou
     */
    public void deactivate(UUID userId, UUID feedId, boolean removeTransactions) {
        tx.executeWithoutResult(s -> {
            BankFeed feed = owned(userId, feedId);
            List<BankFeedEntry> known = entries.findByFeedId(feedId);
            if (removeTransactions) {
                // O saldo fica como estava: apagar lançamentos não muda o dinheiro que há no banco.
                FinancialAccount account = feed.getAccountId() == null ? null
                        : accounts.findByIdAndUserId(feed.getAccountId(), userId).orElse(null);
                BigDecimal before = account == null ? null : accountService.balanceAt(account, today());
                Set<FinancialAccount> touched = undo(feed, known);
                transactions.flush();
                if (account != null) {
                    touched.add(account);
                    account.setInitialBalance(account.getInitialBalance()
                            .add(before.subtract(accountService.balanceAt(account, today()))));
                }
                // Conta que ficou sem nada não guarda um saldo que é de outra.
                touched.stream().filter(a -> !transactions.existsByAccountIdOrDestinationAccountId(a.getId(), a.getId()))
                        .forEach(a -> a.setInitialBalance(BigDecimal.ZERO));
            }
            entries.deleteAll(known);
            feed.setAccountId(null);
            feed.setStartDate(null);
            feed.setLastSyncedAt(null);
            audit.log(userId, "BANK_FEED_DISABLED", "BankFeed", feedId, removeTransactions ? "com os lançamentos" : null);
        });
    }

    /** @return contas que perderam lançamentos */
    private Set<FinancialAccount> undo(BankFeed feed, List<BankFeedEntry> known) {
        Set<FinancialAccount> touched = new HashSet<>();
        Set<UUID> ids = known.stream().map(BankFeedEntry::getTransactionId).filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (ids.isEmpty()) return touched;
        Map<UUID, BankFeedEntry> shared = entries.usedByOthers(feed.getId(), ids).stream()
                .collect(Collectors.toMap(BankFeedEntry::getTransactionId, e -> e, (a, b) -> a));
        Map<UUID, Transaction> byId = transactions.findAllById(ids).stream()
                .collect(Collectors.toMap(Transaction::getId, t -> t));
        for (BankFeedEntry e : known) {
            Transaction t = e.getTransactionId() == null ? null : byId.get(e.getTransactionId());
            if (t == null || !t.getUserId().equals(feed.getUserId())) continue;
            if (e.getOrigin() == BankFeedEntry.Origin.CREATED) {
                BankFeedEntry other = shared.get(t.getId());
                // O outro lado (a fatura no cartão) ainda usa: fica com ele, que apaga quando for desligado.
                if (other == null) {
                    touched.add(t.getAccount());
                    if (t.getDestinationAccount() != null) touched.add(t.getDestinationAccount());
                    transactions.delete(t);
                }
                else if (other.getOrigin() == BankFeedEntry.Origin.MATCHED) other.setOrigin(BankFeedEntry.Origin.CREATED);
            } else if (e.getOrigin() == BankFeedEntry.Origin.CONVERTED && t.getType() == TransactionType.TRANSFER
                    && e.getPreviousCategoryId() != null) {
                categories.findById(e.getPreviousCategoryId()).ifPresent(c -> {
                    t.setType(TransactionType.EXPENSE);
                    t.setDestinationAccount(null);
                    t.setCategory(c);
                });
            }
        }
        return touched;
    }

    // ---------- contas oferecidas ----------

    /** Atualiza a lista de contas da conexão; devolve as da Pluggy pelo id. */
    private Map<String, PluggyClient.Account> discover(OpenFinanceConnection c) {
        Map<String, PluggyClient.Account> remote = new HashMap<>();
        for (PluggyClient.Account a : pluggy.listAccounts(c.getItemId())) {
            if (a.id() != null && kind(a) != null) remote.put(a.id(), a);
        }
        if (remote.isEmpty()) return remote;
        tx.executeWithoutResult(s -> {
            List<BankFeed> local = feeds.findByConnectionId(c.getId());
            Set<String> known = local.stream().map(BankFeed::getExternalId).collect(Collectors.toSet());
            List<PluggyClient.Account> fresh = new ArrayList<>(remote.values().stream()
                    .filter(a -> !known.contains(a.id())).sorted(Comparator.comparing(PluggyClient.Account::id)).toList());
            for (BankFeed f : local) {
                if (remote.containsKey(f.getExternalId())) continue;
                // Autorização refeita: a mesma conta volta com outro id.
                PluggyClient.Account again = fresh.stream()
                        .filter(a -> kind(a) == f.getKind() && Objects.equals(truncate(a.number(), 40), f.getNumber()))
                        .min(Comparator.comparing(a -> difference(a.balance(), f.getBalance()))).orElse(null);
                if (again != null) {
                    fresh.remove(again);
                    f.setExternalId(again.id());
                } else if (!f.isActive()) {
                    feeds.delete(f);
                }
            }
            for (PluggyClient.Account a : fresh) {
                BankFeed f = new BankFeed();
                f.setUserId(c.getUserId());
                f.setConnectionId(c.getId());
                f.setExternalId(a.id());
                f.setKind(kind(a));
                f.setName("");
                local.add(f);
            }
            for (BankFeed f : local) {
                PluggyClient.Account a = remote.get(f.getExternalId());
                if (a == null) continue;
                f.setName(truncate(a.marketingName() != null && !a.marketingName().isBlank() ? a.marketingName()
                        : a.name() != null && !a.name().isBlank() ? a.name() : c.getInstitution(), 120));
                f.setNumber(truncate(a.number(), 40));
                f.setBalance(a.balance() == null ? null : a.balance().setScale(2, RoundingMode.HALF_UP));
                feeds.save(f);
            }
        });
        return remote;
    }

    private PluggyClient.Account remoteAccount(BankFeed feed) {
        OpenFinanceConnection c = connections.findById(feed.getConnectionId())
                .orElseThrow(() -> NotFoundException.of("Conexão"));
        return pluggy.listAccounts(c.getItemId()).stream().filter(a -> feed.getExternalId().equals(a.id())).findFirst()
                .orElseThrow(() -> new BusinessException("O MeuPluggy não devolveu esta conta. Atualize a conexão e tente de novo."));
    }

    /** @param compare consulta a Pluggy para achar a conta que já tem estes lançamentos */
    private List<FeedResponse> describe(UUID userId, boolean compare) {
        List<BankFeed> all = feeds.findByUserIdOrderByCreatedAtAsc(userId);
        Map<UUID, String> institutions = connections.findByUserIdOrderByCreatedAtAsc(userId).stream()
                .collect(Collectors.toMap(OpenFinanceConnection::getId, OpenFinanceConnection::getInstitution));
        List<FinancialAccount> mine = accounts.findByUserIdOrderByNameAsc(userId);
        Map<UUID, String> names = mine.stream()
                .collect(Collectors.toMap(FinancialAccount::getId, FinancialAccount::getName));
        Set<UUID> taken = all.stream().map(BankFeed::getAccountId).filter(Objects::nonNull)
                .collect(Collectors.toCollection(HashSet::new));
        return all.stream()
                .sorted(Comparator.comparing((BankFeed f) -> institutions.getOrDefault(f.getConnectionId(), ""))
                        .thenComparing(BankFeed::getKind)
                        // A conta zerada de mesmo número vem depois e não toma a sugestão da outra.
                        .thenComparing(f -> f.getBalance() == null || f.getBalance().signum() == 0))
                .map(f -> {
                    String institution = institution(institutions.get(f.getConnectionId()), f);
                    Suggestion suggestion = null;
                    Duplicate duplicate = !compare || !f.isActive() ? null : duplicate(f, mine, taken)
                            .map(a -> new Duplicate(a.getId(), a.getName())).orElse(null);
                    if (!f.isActive()) {
                        boolean emptyTwin = f.getKind() == BankFeed.Kind.BANK && f.getBalance() != null
                                && f.getBalance().signum() == 0 && all.stream().anyMatch(o -> o != f
                                && o.getConnectionId().equals(f.getConnectionId()) && o.getKind() == f.getKind()
                                && Objects.equals(o.getNumber(), f.getNumber())
                                && o.getBalance() != null && o.getBalance().signum() != 0);
                        suggestion = suggest(userId, f, institution, mine, taken, emptyTwin, compare);
                        if (suggestion.accountId() != null && !emptyTwin) taken.add(suggestion.accountId());
                    }
                    return new FeedResponse(f.getId(), f.getConnectionId(), institution, f.getName(), f.getNumber(),
                            f.getKind(), f.getBalance(), f.getAccountId(), names.get(f.getAccountId()),
                            f.getStartDate(), f.getLastSyncedAt(), suggestion, duplicate);
                }).toList();
    }

    private Suggestion suggest(UUID userId, BankFeed f, String institution, List<FinancialAccount> mine,
                               Set<UUID> taken, boolean emptyTwin, boolean compare) {
        boolean card = f.getKind() == BankFeed.Kind.CREDIT;
        String bank = bankWord(institution);
        List<FinancialAccount> candidates = mine.stream().filter(a -> !a.isArchived() && !taken.contains(a.getId())
                && (a.getType() == AccountType.CREDIT_CARD) == card).toList();
        // O nome pode não dizer o banco ("Conta bancária"): os lançamentos já importados dizem.
        Same found = compare && !emptyTwin ? sameTransactions(userId, f, candidates) : null;
        FinancialAccount same = found == null ? null : found.account();
        if (same == null) {
            same = candidates.stream()
                    .filter(a -> mentions(a.getInstitution(), bank) || mentions(a.getName(), bank))
                    .min(Comparator.comparing(a -> a.getType() != AccountType.CHECKING)).orElse(null);
        }
        AccountType type = card ? AccountType.CREDIT_CARD
                : BROKER.matcher(StatementParser.normalize(institution)).find() ? AccountType.INVESTMENT
                : AccountType.CHECKING;
        String name = truncate(card ? "Cartão " + institution : institution, 60);
        return new Suggestion(!emptyTwin, same == null ? null : same.getId(), name, type,
                found != null ? found.start() : same == null ? today().minusMonths(MAX_MONTHS) : startFor(userId, same.getId()));
    }

    /** @param last dia do último lançamento em comum: é dali que o extrato continua */
    private record Same(FinancialAccount account, LocalDate last) {
        LocalDate start() {
            return last.minusDays(OVERLAP_DAYS);
        }
    }

    /** A conta em que já está pelo menos metade do extrato do banco, no período que ela cobre. */
    private Same sameTransactions(UUID userId, BankFeed f, List<FinancialAccount> candidates) {
        LocalDate today = today(), from = today.minusDays(COMPARE_DAYS);
        Map<FinancialAccount, List<Transaction>> existing = new LinkedHashMap<>();
        for (FinancialAccount a : candidates) {
            Map<UUID, Transaction> found = new LinkedHashMap<>();
            transactions.findByAccountAndPeriod(userId, a.getId(), from, today).forEach(t -> found.put(t.getId(), t));
            transactions.findTransfers(userId, a.getId(), from, today).forEach(t -> found.put(t.getId(), t));
            if (found.size() >= MIN_SAME) existing.put(a, List.copyOf(found.values()));
        }
        if (existing.isEmpty()) return null;
        List<BankFeedRow> rows;
        try {
            rows = pluggy.listTransactions(f.getExternalId(), from).stream().map(t -> BankFeedRow.from(t, null))
                    .filter(Objects::nonNull).filter(r -> !r.pending()).toList();
        } catch (BusinessException e) {
            log.warn("Não foi possível comparar o extrato {}: {}", f.getId(), e.getMessage());
            return null;
        }
        Same best = null;
        int most = MIN_SAME - 1;
        for (var e : existing.entrySet()) {
            LocalDate first = e.getValue().stream().map(Transaction::getDate).min(Comparator.naturalOrder()).orElseThrow();
            LocalDate last = e.getValue().stream().map(Transaction::getDate).max(Comparator.naturalOrder()).orElseThrow();
            List<BankFeedRow> covered = rows.stream()
                    .filter(r -> !r.date().isBefore(first) && !r.date().isAfter(last)).toList();
            Map<String, Transaction> found = new BankFeedMatcher(e.getKey().getId(), e.getValue()).match(covered, Set.of());
            int same = found.size();
            if (same > most && same * 2 >= covered.size()) {
                best = new Same(e.getKey(), found.values().stream().map(Transaction::getDate)
                        .max(Comparator.naturalOrder()).orElseThrow());
                most = same;
            }
        }
        return best;
    }

    /** Emenda com o último lançamento da conta; sem nenhum, os 12 meses. */
    private LocalDate startFor(UUID userId, UUID accountId) {
        LocalDate oldest = today().minusMonths(MAX_MONTHS);
        return transactions.findLastDate(userId, accountId, today())
                .map(d -> d.minusDays(OVERLAP_DAYS)).filter(d -> d.isAfter(oldest)).orElse(oldest);
    }

    private UUID createAccount(UUID userId, Suggestion s, PluggyClient.Account remote) {
        String base = s.newName();
        String name = base;
        for (int n = 2; accounts.existsByUserIdAndNameIgnoreCase(userId, name); n++) name = base + " " + n;
        boolean card = s.newType() == AccountType.CREDIT_CARD;
        PluggyClient.CreditData credit = remote.creditData();
        String institution = card && base.startsWith("Cartão ") ? base.substring(7) : base;
        return accountService.create(userId, new AccountRequest(name, s.newType(), institution, BigDecimal.ZERO,
                card && credit != null ? credit.creditLimit() : null, null, false,
                card && credit != null ? day(credit.balanceCloseDate()) : null,
                card && credit != null ? day(credit.balanceDueDate()) : null, null)).id();
    }

    private static Integer day(String iso) {
        LocalDate d = BankFeedRow.parseDate(iso);
        return d == null ? null : d.getDayOfMonth();
    }

    private static BankFeed.Kind kind(PluggyClient.Account a) {
        return "BANK".equals(a.type()) ? BankFeed.Kind.BANK : "CREDIT".equals(a.type()) ? BankFeed.Kind.CREDIT : null;
    }

    /** Em algumas conexões a instituição vem só como "MeuPluggy"; o nome da conta diz mais. */
    private static String institution(String connection, BankFeed f) {
        return connection == null || "MeuPluggy".equalsIgnoreCase(connection) ? f.getName() : connection;
    }

    /** "XP Banking" -> "xp"; "Banco Inter" -> "inter". */
    private static String bankWord(String institution) {
        for (String w : StatementParser.normalize(institution).split("[^a-z0-9]+")) {
            if (w.length() >= 2 && !Set.of("banco", "caixa", "conta", "cartao").contains(w)) return w;
        }
        return StatementParser.normalize(institution);
    }

    private static boolean mentions(String text, String word) {
        return !word.isEmpty() && (" " + StatementParser.normalize(text).replaceAll("[^a-z0-9]+", " ") + " ")
                .contains(" " + word + " ");
    }

    private static BigDecimal difference(BigDecimal a, BigDecimal b) {
        return (a == null ? BigDecimal.ZERO : a).subtract(b == null ? BigDecimal.ZERO : b).abs();
    }

    private boolean available(UUID userId) {
        return pluggy.enabled() && openFinance.personal(userId);
    }

    private void checkAvailable(UUID userId) {
        if (!available(userId)) throw new BusinessException("O extrato automático ainda não está disponível.");
    }

    private BankFeed owned(UUID userId, UUID id) {
        return feeds.findByIdAndUserId(id, userId).orElseThrow(() -> NotFoundException.of("Conta conectada"));
    }

    private static LocalDate today() {
        return LocalDate.now(SAO_PAULO);
    }

    private static String truncate(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max);
    }
}
