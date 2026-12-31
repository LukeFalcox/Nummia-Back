package com.devfalco.nummia.investment;

import com.devfalco.nummia.billing.PlanService;
import com.devfalco.nummia.common.exception.BusinessException;
import com.devfalco.nummia.common.exception.NotFoundException;
import com.devfalco.nummia.config.NummiaProperties;
import com.devfalco.nummia.investment.dto.ConnectTokenResponse;
import com.devfalco.nummia.investment.dto.ConnectionResponse;
import com.devfalco.nummia.investment.dto.OpenFinanceStatusResponse;
import com.devfalco.nummia.investment.pluggy.PluggyClient;
import com.devfalco.nummia.user.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Conexões do Open Finance pela Pluggy. O navegador abre o widget Pluggy Connect com um token
 * gerado aqui; quando o usuário autoriza, o front registra o item e os investimentos são copiados
 * para a tabela {@code investments} (e atualizados todo dia por {@link OpenFinanceSyncScheduler}).
 *
 * <p>A conta de {@code nummia.open-finance.personal-email} não usa o widget: cola o código da conexão
 * que ela mesma autorizou no MeuPluggy. Os itens dela continuam sendo administrados lá.
 *
 * <p>As chamadas à Pluggy ficam fora das transações do banco.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OpenFinanceService {

    private final PluggyClient pluggy;
    private final OpenFinanceConnectionRepository connections;
    private final InvestmentRepository investments;
    private final InvestmentIncomeService income;
    private final PlanService plans;
    private final UserRepository users;
    private final NummiaProperties properties;
    private final TransactionTemplate tx;

    public OpenFinanceStatusResponse status(UUID userId) {
        boolean personal = personal(userId);
        // Uso pessoal do MeuPluggy não tem custo: não passa pelo limite do plano.
        Integer max = personal ? null : plans.maxOpenFinanceConnections(userId);
        boolean canConnect = max == null || connections.countByUserId(userId) < max;
        boolean enabled = pluggy.enabled() && (personal || properties.openFinance().openToAll());
        return new OpenFinanceStatusResponse(enabled, pluggy.includeSandbox(), canConnect, max, personal);
    }

    public List<ConnectionResponse> list(UUID userId) {
        return connections.findByUserIdOrderByCreatedAtAsc(userId).stream()
                .map(c -> ConnectionResponse.from(c, investments.findByConnectionId(c.getId()).size()))
                .toList();
    }

    /** Token para o widget: conexão nova (respeitando o plano) ou reconexão de uma existente. */
    public ConnectTokenResponse connectToken(UUID userId, UUID connectionId) {
        checkWidgetAllowed();
        String itemId = null;
        if (connectionId != null) {
            itemId = owned(userId, connectionId).getItemId();
        } else {
            plans.checkCanConnectOpenFinance(userId);
        }
        String token = pluggy.createConnectToken(userId.toString(), itemId);
        return new ConnectTokenResponse(token, itemId, pluggy.includeSandbox());
    }

    /**
     * Registra o item (do widget ou do MeuPluggy) e já traz os investimentos.
     *
     * @param connectionId conexão do MeuPluggy que troca de código: ele muda quando a autorização é
     *                     renovada. Null = conexão nova
     */
    public ConnectionResponse register(UUID userId, String itemId, UUID connectionId) {
        boolean personal = personal(userId);
        if (!personal) checkWidgetAllowed();
        PluggyClient.Item item = pluggy.getItem(itemId);
        if (item == null || !personal && !userId.toString().equals(item.clientUserId())) {
            // Item de outra pessoa (ou criado fora do Nummia): não revela que existe.
            throw NotFoundException.of("Conexão");
        }
        var existing = connections.findByItemId(itemId);
        if (existing.isPresent() && !existing.get().getUserId().equals(userId)) {
            throw NotFoundException.of("Conexão");
        }
        OpenFinanceConnection replaced = personal && connectionId != null && existing.isEmpty()
                ? owned(userId, connectionId) : null;
        if (existing.isEmpty() && !personal) {
            plans.checkCanConnectOpenFinance(userId);
        }
        UUID id = tx.execute(s -> {
            OpenFinanceConnection c = existing.orElseGet(() -> replaced == null ? new OpenFinanceConnection() : replaced);
            c.setUserId(userId);
            c.setItemId(itemId);
            applyItem(c, item);
            return connections.save(c).getId();
        });
        return sync(id);
    }

    /** Busca na Pluggy o estado do item e os investimentos, e atualiza a cópia local. */
    public ConnectionResponse sync(UUID userId, UUID connectionId) {
        return sync(owned(userId, connectionId).getId());
    }

    public ConnectionResponse sync(UUID connectionId) {
        OpenFinanceConnection current = connections.findById(connectionId)
                .orElseThrow(() -> NotFoundException.of("Conexão"));
        PluggyClient.Item item = pluggy.getItem(current.getItemId());
        List<PluggyClient.Investment> remote = pluggy.listInvestments(current.getItemId());
        return tx.execute(s -> {
            OpenFinanceConnection c = connections.findById(connectionId)
                    .orElseThrow(() -> NotFoundException.of("Conexão"));
            applyItem(c, item);
            if (remote.isEmpty() && !"UPDATED".equals(c.getStatus())) {
                // Autorização vencida ou banco fora do ar: mantém a última carteira conhecida.
                return ConnectionResponse.from(connections.save(c), investments.findByConnectionId(c.getId()).size());
            }
            c.setLastSyncedAt(Instant.now());
            int count = replaceInvestments(c, remote);
            connections.saveAndFlush(c);
            income.fillInvestedAmounts(c.getUserId());
            return ConnectionResponse.from(c, count);
        });
    }

    /** Desconecta: apaga o consentimento na Pluggy e os investimentos trazidos por ele. */
    public void delete(UUID userId, UUID connectionId) {
        OpenFinanceConnection c = owned(userId, connectionId);
        if (!personal(userId)) pluggy.deleteItem(c.getItemId());
        tx.executeWithoutResult(s -> connections.deleteById(c.getId()));
    }

    /** Na exclusão da conta: revoga os consentimentos na Pluggy (os dados locais caem em cascata). */
    public void revokeAll(UUID userId) {
        if (!pluggy.enabled() || personal(userId)) return;
        for (OpenFinanceConnection c : connections.findByUserIdOrderByCreatedAtAsc(userId)) {
            pluggy.deleteItem(c.getItemId());
        }
    }

    /** A conta que lê os próprios dados pelo MeuPluggy. */
    public boolean personal(UUID userId) {
        return users.findById(userId).map(u -> properties.openFinance().isPersonal(u.getEmail())).orElse(false);
    }

    private void checkWidgetAllowed() {
        if (!properties.openFinance().openToAll()) {
            throw new BusinessException("O Open Finance ainda não está disponível.");
        }
    }

    private OpenFinanceConnection owned(UUID userId, UUID connectionId) {
        return connections.findByIdAndUserId(connectionId, userId)
                .orElseThrow(() -> NotFoundException.of("Conexão"));
    }

    private static void applyItem(OpenFinanceConnection c, PluggyClient.Item item) {
        if (item == null) throw new BusinessException("Conexão não encontrada no Open Finance.");
        var connector = item.connector();
        c.setInstitution(truncate(connector != null && connector.name() != null ? connector.name() : "Instituição", 120));
        c.setImageUrl(connector == null ? null : truncate(connector.imageUrl(), 500));
        String color = connector == null ? null : connector.primaryColor();
        c.setPrimaryColor(color == null || color.isBlank() ? null
                : truncate(color.startsWith("#") ? color : "#" + color, 7));
        c.setStatus(item.status() == null ? "UPDATING" : truncate(item.status(), 40));
        c.setErrorMessage(item.error() == null ? null : truncate(item.error().message(), 500));
    }

    /** Troca os investimentos da conexão pelos da Pluggy, mantendo os ids dos que continuam. */
    private int replaceInvestments(OpenFinanceConnection c, List<PluggyClient.Investment> remote) {
        Map<String, Investment> local = new HashMap<>();
        for (Investment i : investments.findByConnectionId(c.getId())) {
            local.put(i.getExternalId(), i);
        }
        Set<String> seen = new HashSet<>();
        for (PluggyClient.Investment r : remote) {
            if (r.id() == null || "TOTAL_WITHDRAWAL".equals(r.status()) || !seen.add(r.id())) continue;
            Investment i = local.remove(r.id());
            if (i == null) {
                i = new Investment();
                i.setUserId(c.getUserId());
                i.setConnectionId(c.getId());
                i.setExternalId(r.id());
                i.setSource(InvestmentSource.OPEN_FINANCE);
            }
            apply(i, r, c.getInstitution());
            investments.save(i);
        }
        investments.deleteAll(local.values());
        return seen.size();
    }

    static void apply(Investment i, PluggyClient.Investment r, String connectionName) {
        InvestmentType type = InvestmentType.fromPluggy(r.type());
        LocalDate due = date(r.dueDate());
        i.setType(type);
        i.setCode(truncate(OpenFinanceNames.code(r.code(), type), 40));
        i.setName(truncate(OpenFinanceNames.name(r.name(), type, r.subtype(), due), 200));
        // Há FIIs que chegam como ação (PCIP11).
        boolean realEstate = type == InvestmentType.EQUITY && (r.subtype() == null || "STOCK".equals(r.subtype()))
                && AssetClass.isRealEstate(i);
        i.setSubtype(realEstate ? "REAL_ESTATE_FUND" : truncate(r.subtype(), 40));
        // O emissor de um FII ou CDB não é onde o dinheiro está: só vale se a conexão não diz o banco.
        String institution = r.institution() != null && r.institution().name() != null ? r.institution().name()
                : r.issuer() != null && "MeuPluggy".equalsIgnoreCase(connectionName) ? r.issuer() : connectionName;
        i.setInstitution(truncate(institution, 120));
        BigDecimal balance = r.balance() != null ? r.balance() : r.amount();
        // Na renda fixa, balance já desconta o imposto; o Nummia guarda o saldo bruto, como na B3.
        if (type == InvestmentType.FIXED_INCOME && balance != null && r.amount() != null) balance = balance.max(r.amount());
        i.setBalance(money(balance == null || balance.signum() < 0 ? BigDecimal.ZERO : balance));
        i.setInvestedAmount(r.amountOriginal() == null || r.amountOriginal().signum() <= 0 ? null
                : money(r.amountOriginal()));
        i.setQuantity(r.quantity() == null ? null : r.quantity().setScale(8, RoundingMode.HALF_UP));
        // Pós-fixado: % do indexador (ex.: 110% do CDI). Pré: taxa fixa ao ano.
        // Nos de inflação vale a taxa somada ao índice (IPCA + 6%), não o percentual dele (100%).
        boolean inflation = "IPCA".equals(r.rateType()) || "IGPM".equals(r.rateType());
        BigDecimal rate = inflation && r.fixedAnnualRate() != null ? r.fixedAnnualRate()
                : r.rateType() != null && r.rate() != null ? r.rate()
                : r.fixedAnnualRate() != null ? r.fixedAnnualRate() : r.annualRate();
        i.setAnnualRate(rate == null ? null : rate.setScale(4, RoundingMode.HALF_UP));
        i.setRateType(truncate(r.rateType(), 20));
        i.setDueDate(due);
    }

    private static BigDecimal money(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }

    private static LocalDate date(String iso) {
        if (iso == null || iso.length() < 10) return null;
        try {
            return LocalDate.parse(iso.substring(0, 10));
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private static String truncate(String s, int max) {
        return s == null ? null : s.length() <= max ? s : s.substring(0, max);
    }
}
