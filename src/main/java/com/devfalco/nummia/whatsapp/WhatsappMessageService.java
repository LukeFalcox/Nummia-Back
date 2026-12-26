package com.devfalco.nummia.whatsapp;

import com.devfalco.nummia.account.AccountRepository;
import com.devfalco.nummia.account.AccountService;
import com.devfalco.nummia.account.AccountType;
import com.devfalco.nummia.account.FinancialAccount;
import com.devfalco.nummia.account.dto.AccountRequest;
import com.devfalco.nummia.category.CategoryType;
import com.devfalco.nummia.config.NummiaProperties;
import com.devfalco.nummia.household.HouseholdMemberRepository;
import com.devfalco.nummia.security.TokenHasher;
import com.devfalco.nummia.transaction.TransactionRepository;
import com.devfalco.nummia.transaction.TransactionService;
import com.devfalco.nummia.transaction.TransactionType;
import com.devfalco.nummia.transaction.dto.TransactionRequest;
import com.devfalco.nummia.transaction.dto.TransactionResponse;
import com.devfalco.nummia.transaction.importer.CategoryGuesser;
import com.devfalco.nummia.user.User;
import com.devfalco.nummia.user.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Trata cada mensagem recebida: conecta, lança, desfaz ou explica. Devolve a resposta, se houver. */
@Service
@RequiredArgsConstructor
public class WhatsappMessageService {

    static final ZoneId ZONE = ZoneId.of("America/Sao_Paulo");
    /** Lançamentos por mensagem (um por linha). */
    static final int MAX_LINES = 10;
    /** A Meta só entrega resposta de texto até 24 horas depois da mensagem da pessoa. */
    private static final Duration REPLY_WINDOW = Duration.ofHours(23);
    private static final Duration UNDO_WINDOW = Duration.ofHours(24);
    private static final Duration KEEP_MESSAGES = Duration.ofDays(30);

    private static final Pattern CONNECT = Pattern.compile("conectar\\s+([a-z0-9]{8})");
    private static final Set<String> HELP = Set.of("ajuda", "help", "menu", "oi", "ola", "bom dia", "boa tarde", "boa noite");
    /** Ordem de escolha quando a pessoa não definiu a conta padrão. */
    private static final List<AccountType> ACCOUNT_ORDER = List.of(AccountType.CHECKING, AccountType.WALLET,
            AccountType.CREDIT_CARD, AccountType.SAVINGS, AccountType.OTHER, AccountType.INVESTMENT);

    private static final String EXAMPLES = """
            Escreva o gasto e o valor, por exemplo:
            • mercado 87
            • uber 23,50 ontem
            • farmácia 40 nubank (com o nome da conta)
            • recebi 500 freela

            Para apagar o último, responda *desfazer*.""";

    private final WhatsappLinkService linkService;
    private final WhatsappMessageRepository messages;
    private final WhatsappUsageRepository usage;
    private final WhatsappReplyBudget replies;
    private final TransactionService transactionService;
    private final TransactionRepository transactions;
    private final CategoryGuesser categories;
    private final AccountService accountService;
    private final AccountRepository accounts;
    private final HouseholdMemberRepository household;
    private final UserRepository users;
    private final NummiaProperties properties;

    /** Resposta a enviar depois que o lançamento estiver gravado. */
    @Transactional
    public Optional<String> handle(IncomingMessage in) {
        if (messages.existsById(in.id())) return Optional.empty(); // reenvio da Meta
        WhatsappMessage record = new WhatsappMessage();
        record.setId(in.id());
        record.setReceivedAt(Instant.now());

        String text = in.text() == null ? "" : in.text().strip();
        String command = ExpenseMessageParser.normalize(text).replaceAll("[.!?]+$", "");
        WhatsappLink link = linkService.findSender(in.phone(), in.metaUserId()).orElse(null);
        String reply;

        Matcher connect = CONNECT.matcher(command);
        if (connect.matches()) {
            WhatsappLink connected = linkService.connect(connect.group(1), in.phone(), in.metaUserId()).orElse(null);
            if (connected != null) link = connected;
            reply = connected == null
                    ? "Este código não vale mais. Gere outro no Nummia, em Configurações."
                    : "Pronto, %s! Este WhatsApp está conectado ao seu Nummia.\n\n%s".formatted(firstName(connected.getUserId()), EXAMPLES);
        } else if (link == null) {
            reply = "Este WhatsApp ainda não está conectado ao Nummia. Entre em %s/configuracoes e toque em Conectar WhatsApp."
                    .formatted(properties.frontendUrl());
        } else if (command.equals("desconectar")) {
            linkService.disconnect(link.getUserId());
            reply = "Pronto, este WhatsApp foi desconectado. O que você já lançou continua no Nummia.";
        } else if (command.equals("desfazer")) {
            reply = undo(link.getUserId());
        } else if (in.text() == null) {
            reply = "Por enquanto só leio texto.\n\n" + EXAMPLES;
        } else if (command.isEmpty() || HELP.contains(command)) {
            reply = EXAMPLES;
        } else {
            reply = register(link, text, LocalDate.ofInstant(in.sentAt(), ZONE), record);
        }

        record.setUserId(link == null ? null : link.getUserId());
        messages.save(record);

        if (in.sentAt().isBefore(Instant.now().minus(REPLY_WINDOW))) return Optional.empty();
        boolean known = link != null;
        String sender = known ? link.getUserId().toString()
                : TokenHasher.sha256(in.metaUserId() != null ? in.metaUserId() : in.phone());
        int left = replies.take(sender, known);
        if (left < 0) return Optional.empty();
        if (known && left == 0) {
            reply += "\n\nEsta foi a última confirmação deste mês. Pode continuar mandando: os gastos entram do mesmo jeito.";
        }
        return Optional.of(reply);
    }

    private String register(WhatsappLink link, String text, LocalDate today, WhatsappMessage record) {
        UUID userId = link.getUserId();
        List<String> lines = Arrays.stream(text.split("\\R")).map(String::strip).filter(l -> !l.isEmpty()).toList();
        if (lines.size() > MAX_LINES) {
            return "Mande até %d lançamentos por mensagem. Nada foi lançado.".formatted(MAX_LINES);
        }
        UUID ownerId = household.findOwnerIdByMemberId(userId).orElse(userId);
        List<FinancialAccount> active = null;
        List<TransactionResponse> created = new ArrayList<>();
        List<String> problems = new ArrayList<>();
        for (String line : lines) {
            if (ExpenseMessageParser.hasInstallments(line)) {
                problems.add("Compra parcelada ainda é só pelo app: " + shorten(line));
                continue;
            }
            var entry = ExpenseMessageParser.parse(line, today).orElse(null);
            if (entry == null) {
                problems.add("Não achei o valor em: " + shorten(line));
                continue;
            }
            if (active == null) active = activeAccounts(ownerId, userId);
            String description = entry.description();
            FinancialAccount account = null;
            for (FinancialAccount a : active) {
                int words = ExpenseMessageParser.trailingNameWords(description, a.getName());
                if (words > 0) {
                    account = a;
                    description = ExpenseMessageParser.dropTrailingWords(description, words);
                    break;
                }
            }
            if (account == null) account = defaultAccount(link, active);
            CategoryType type = entry.income() ? CategoryType.INCOME : CategoryType.EXPENSE;
            UUID categoryId = categories.guess(ownerId, type, description);
            if (categoryId == null) {
                problems.add("Você não tem nenhuma categoria ativa para: " + shorten(line));
                continue;
            }
            if (description.isBlank()) description = entry.income() ? "Receita pelo WhatsApp" : "Gasto pelo WhatsApp";
            created.add(transactionService.createSingle(ownerId, userId, new TransactionRequest(
                    entry.income() ? TransactionType.INCOME : TransactionType.EXPENSE, entry.amount(), description,
                    entry.date(), account.getId(), null, categoryId, null, false, null, null, null)));
        }
        if (created.isEmpty()) return String.join("\n", problems) + "\n\n" + EXAMPLES;

        record.setTransactionIds(created.stream().map(t -> t.id().toString()).collect(Collectors.joining(",")));
        StringBuilder reply = new StringBuilder();
        for (TransactionResponse t : created) reply.append(line(t, today)).append('\n');
        problems.forEach(p -> reply.append("✗ ").append(p).append('\n'));
        return reply.append("\nErrou? Responda *desfazer*.").toString();
    }

    private String undo(UUID userId) {
        WhatsappMessage last = messages
                .findFirstByUserIdAndTransactionIdsIsNotNullAndReceivedAtAfterOrderByReceivedAtDesc(
                        userId, Instant.now().minus(UNDO_WINDOW)).orElse(null);
        if (last == null) return "Não achei nada para desfazer nas últimas 24 horas.";
        UUID ownerId = household.findOwnerIdByMemberId(userId).orElse(userId);
        List<String> removed = new ArrayList<>();
        for (String raw : last.getTransactionIds().split(",")) {
            // pode já ter sido apagado no app
            transactions.findByIdAndUserId(UUID.fromString(raw), ownerId).ifPresent(t -> {
                removed.add("%s, %s".formatted(t.getDescription(), money(t.getAmount())));
                transactionService.delete(ownerId, t.getId());
            });
        }
        last.setTransactionIds(null);
        return removed.isEmpty() ? "Esse lançamento já tinha sido apagado no app." : "Apagado: " + String.join("; ", removed) + ".";
    }

    /** Contas ativas, a preferida primeiro. Sem nenhuma, cria a "Carteira", como o app faz. */
    private List<FinancialAccount> activeAccounts(UUID ownerId, UUID userId) {
        List<FinancialAccount> active = accounts.findByUserIdAndArchivedFalseOrderByNameAsc(ownerId);
        if (active.isEmpty()) {
            String name = "Carteira";
            for (int n = 2; accounts.existsByUserIdAndNameIgnoreCase(ownerId, name); n++) name = "Carteira " + n;
            UUID id = accountService.create(ownerId, new AccountRequest(name, AccountType.WALLET, null, BigDecimal.ZERO,
                    null, null, false, null, null, userId.toString())).id();
            return List.of(accountService.get(ownerId, id));
        }
        return active.stream().sorted(Comparator.comparingInt(a -> ACCOUNT_ORDER.indexOf(a.getType()))).toList();
    }

    private static FinancialAccount defaultAccount(WhatsappLink link, List<FinancialAccount> active) {
        return active.stream().filter(a -> a.getId().equals(link.getDefaultAccountId())).findFirst()
                .orElse(active.getFirst());
    }

    private static String line(TransactionResponse t, LocalDate today) {
        String when = t.date().equals(today) ? "" : " · " + t.date().format(DateTimeFormatter.ofPattern("dd/MM"));
        return "✓ *%s*: %s%s\n%s · %s%s".formatted(t.description(), t.type() == TransactionType.INCOME ? "+" : "",
                money(t.amount()), t.category().name(), t.account().name(), when);
    }

    private static String money(BigDecimal value) {
        // o formato pt-BR usa espaço inseparável, que alguns celulares mostram estranho
        return NumberFormat.getCurrencyInstance(Locale.of("pt", "BR")).format(value).replace('\u00a0', ' ');
    }

    private static String shorten(String line) {
        return "“" + (line.length() > 60 ? line.substring(0, 60) + "…" : line) + "”";
    }

    private String firstName(UUID userId) {
        return users.findById(userId).map(User::getName).map(n -> n.strip().split("\\s+")[0]).orElse("tudo certo");
    }

    /** Apaga o que só serve por alguns dias: ids de mensagens e contadores de meses passados. */
    @Transactional
    @Scheduled(cron = "${nummia.schedules.whatsapp-cleanup:0 40 3 * * *}")
    public void cleanUp() {
        messages.deleteOlderThan(Instant.now().minus(KEEP_MESSAGES));
        usage.deleteBefore(YearMonth.parse(WhatsappReplyBudget.month()).minusMonths(2).toString());
    }
}
