package com.devfalco.nummia.investment.fundamentals;

import com.devfalco.nummia.investment.Investment;
import com.devfalco.nummia.investment.InvestmentMovement;
import com.devfalco.nummia.investment.InvestmentMovementRepository;
import com.devfalco.nummia.investment.InvestmentRepository;
import com.devfalco.nummia.investment.InvestmentSource;
import com.devfalco.nummia.investment.InvestmentType;
import com.devfalco.nummia.investment.StockQuoteService;
import com.devfalco.nummia.investment.fundamentals.AssetFundamentals.Kind;
import com.devfalco.nummia.support.IntegrationTest;
import com.sun.net.httpserver.HttpServer;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AssetDetailsIntegrationTest extends IntegrationTest {

    private static final LocalDate TODAY = LocalDate.now();

    @Autowired
    private FundamentalsService service;
    @Autowired
    private AssetFundamentalsRepository repository;
    @Autowired
    private InvestmentRepository investments;
    @Autowired
    private InvestmentMovementRepository movements;

    @Autowired
    private StockQuoteService quoteService;

    private String token;
    private UUID userId;

    private static HttpServer server;
    private static volatile String quotePrice;
    private static final AtomicInteger quoteCalls = new AtomicInteger();
    private Map<?, ?> quotes;

    @DynamicPropertySource
    static void quotes(DynamicPropertyRegistry registry) throws IOException {
        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/quote/", exchange -> {
            quoteCalls.incrementAndGet();
            boolean ok = quotePrice != null && "Bearer token-teste".equals(exchange.getRequestHeaders().getFirst("Authorization"));
            byte[] body = (ok ? "{\"results\":[{\"symbol\":\"AAAA11\",\"regularMarketPrice\":" + quotePrice
                    + ",\"regularMarketTime\":\"" + Instant.now() + "\",\"outro\":1}]}" : "{\"error\":true}")
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(ok ? 200 : 429, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        registry.add("nummia.quotes.token", () -> "token-teste");
        registry.add("nummia.quotes.base-url", () -> "http://localhost:" + server.getAddress().getPort());
    }

    @AfterAll
    static void stop() {
        server.stop(0);
    }

    @BeforeEach
    void setUp() throws Exception {
        quotePrice = null;
        quotes = (Map<?, ?>) ReflectionTestUtils.getField(quoteService, "quotes");
        quotes.clear();
        repository.deleteAll();
        token = registerUser();
        userId = UUID.fromString(JsonPath.read(getJson(token, "/api/users/me").andReturn().getResponse()
                .getContentAsString(), "$.id"));
        saveFund("100", TODAY.minusMonths(2));
    }

    private void saveFund(String unitValue, LocalDate date) {
        service.save(Kind.FUND, Map.of("AAAA11", new FundData("Fundo A", "Logística", "Ativa", "Adm", null, date,
                BigDecimal.TEN, BigDecimal.ONE, new BigDecimal(unitValue), 10, new BigDecimal("9.60"), List.of(), List.of(),
                null, "11.111.111/0001-11", "INVESTIDORES EM GERAL", "Indeterminado", null, BigDecimal.ONE, null)),
                FundData::referenceDate);
    }

    private UUID investment(InvestmentType type, String code, String name, String quantity, String balance) {
        Investment i = new Investment();
        i.setUserId(userId);
        i.setSource(InvestmentSource.B3);
        i.setType(type);
        i.setCode(code);
        i.setName(name);
        i.setQuantity(quantity == null ? null : new BigDecimal(quantity));
        i.setBalance(new BigDecimal(balance));
        return investments.save(i).getId();
    }

    private void movement(LocalDate date, String kind, String quantity, String unitPrice, String amount) {
        InvestmentMovement m = new InvestmentMovement();
        m.setUserId(userId);
        m.setDate(date);
        m.setCredit(true);
        m.setKind(kind);
        m.setProduct("AAAA11 - FUNDO A");
        m.setTicker("AAAA11");
        m.setQuantity(new BigDecimal(quantity));
        m.setUnitPrice(unitPrice == null ? null : new BigDecimal(unitPrice));
        m.setAmount(amount == null ? null : new BigDecimal(amount));
        movements.save(m);
    }

    private String url(UUID id) {
        return "/api/investments/" + id + "/details";
    }

    @Test
    void joinsThePortfolioPriceWithTheFundReport() throws Exception {
        UUID id = investment(InvestmentType.EQUITY, "AAAA11", "FII A", "10", "900");
        getJson(token, url(id)).andExpect(status().isOk())
                .andExpect(jsonPath("$.price").value(90))
                .andExpect(jsonPath("$.priceToBook").value(0.9))
                .andExpect(jsonPath("$.dividendYield.percent").value(9.6))
                .andExpect(jsonPath("$.dividendYield.source").value("CVM"))
                .andExpect(jsonPath("$.fund.name").value("Fundo A"));
        // Cada pessoa só abre o que é dela.
        getJson(registerUser(), url(id)).andExpect(status().isNotFound());
        getJson(null, url(id)).andExpect(status().isUnauthorized());
    }

    @Test
    void listsTheSectorAndTheFundType() throws Exception {
        service.save(Kind.FUND, Map.of("BBBB11", new FundData("Fundo B", null, null, null, null, TODAY, null, null, null,
                null, null, List.of(), List.of(new FundData.Slice(FundData.AssetKind.CREDIT, new BigDecimal("70")),
                new FundData.Slice(FundData.AssetKind.CASH, new BigDecimal("20")),
                new FundData.Slice(FundData.AssetKind.FUNDS, BigDecimal.TEN)), null, null, null, null, null, null, null)),
                FundData::referenceDate);
        service.save(Kind.COMPANY, Map.of("CCCC3", new CompanyData("Empresa C", "Bancos", TODAY, null, null, null, null,
                null, null, null, 1, null)), CompanyData::referenceDate);
        investment(InvestmentType.EQUITY, "BBBB11", "FII B", "10", "900");
        investment(InvestmentType.EQUITY, "CCCC3F", "Empresa C", "10", "800");
        investment(InvestmentType.EQUITY, "AAAA11", "FII A", "10", "700");
        investment(InvestmentType.FIXED_INCOME, null, "CDB", null, "600");
        int calls = quoteCalls.get();
        getJson(token, "/api/investments").andExpect(status().isOk())
                .andExpect(jsonPath("$[0].fundType").value("PAPER"))
                .andExpect(jsonPath("$[0].sector").doesNotExist())
                .andExpect(jsonPath("$[1].sector").value("Bancos"))
                .andExpect(jsonPath("$[1].fundType").doesNotExist())
                // Fundo sem composição informada: sem tipo.
                .andExpect(jsonPath("$[2].fundType").doesNotExist())
                .andExpect(jsonPath("$[3].sector").doesNotExist());
        // A lista não gasta consulta de cotação.
        assertThat(quoteCalls.get()).isEqualTo(calls);
    }

    @Test
    void usesTheMarketQuoteWhenThereIsOne() throws Exception {
        UUID id = investment(InvestmentType.EQUITY, "AAAA11", "FII A", "10", "900");
        quotes.clear();
        quotePrice = "95";
        getJson(token, url(id)).andExpect(jsonPath("$.price").value(90))
                .andExpect(jsonPath("$.quote.price").value(95))
                .andExpect(jsonPath("$.quote.at").exists())
                .andExpect(jsonPath("$.priceToBook").value(0.95));
        // A cotação fica guardada: abrir de novo não gasta outra consulta.
        int calls = quoteCalls.get();
        getJson(token, url(id)).andExpect(jsonPath("$.quote.price").value(95));
        assertThat(quoteCalls.get()).isEqualTo(calls);

        quotes.clear();
        quotePrice = null;
        getJson(token, url(id)).andExpect(jsonPath("$.quote").doesNotExist())
                .andExpect(jsonPath("$.priceToBook").value(0.9));
    }

    @Test
    void prefersWhatTheAssetReallyPaid() throws Exception {
        UUID id = investment(InvestmentType.EQUITY, "AAAA11", "FII A", "10", "1000");
        movement(TODAY.minusMonths(20), "transferencia - liquidacao", "10", "100", "1000");
        for (int m = 0; m < 12; m++) movement(TODAY.minusMonths(m), "rendimento", "10", "0.70", "7");
        // O mesmo pagamento em outra corretora não conta duas vezes no rendimento.
        movement(TODAY, "rendimento", "5", "0.70", "3.50");
        getJson(token, url(id))
                .andExpect(jsonPath("$.dividendYield.percent").value(8.4))
                .andExpect(jsonPath("$.dividendYield.source").value("MOVEMENTS"))
                .andExpect(jsonPath("$.receivedLast12Months").value(87.5))
                .andExpect(jsonPath("$.payments.length()").value(12))
                .andExpect(jsonPath("$.payments[0].amount").value(10.5));
    }

    @Test
    void hidesPriceToBookWhenTheReportIsFromBeforeASplit() throws Exception {
        UUID id = investment(InvestmentType.EQUITY, "AAAA11", "FII A", "100", "5000");
        movement(TODAY.minusDays(3), "desdobro", "50", null, null);
        getJson(token, url(id)).andExpect(jsonPath("$.eventAfterReport").value(true))
                .andExpect(jsonPath("$.priceToBook").doesNotExist());
        // Sem a Movimentação, o preço fora de qualquer faixa razoável também acusa.
        UUID other = investment(InvestmentType.EQUITY, "AAAA11", "FII A", "100", "1000");
        movements.deleteAll();
        getJson(token, url(other)).andExpect(jsonPath("$.eventAfterReport").value(false))
                .andExpect(jsonPath("$.priceToBook").doesNotExist());
    }

    @Test
    void showsCompaniesAndWhatHasNoPublicData() throws Exception {
        service.save(Kind.COMPANY, Map.of("BETA3", new CompanyData("BETA S.A.", null, TODAY.minusMonths(1),
                BigDecimal.TEN, null, BigDecimal.TEN, null, null, new BigDecimal("2"), new BigDecimal("10"), 1, new BigDecimal("1.20"))),
                CompanyData::referenceDate);
        UUID stock = investment(InvestmentType.EQUITY, null, "BETA3F - BETA S.A.", "4", "80");
        getJson(token, url(stock)).andExpect(jsonPath("$.ticker").value("BETA3"))
                .andExpect(jsonPath("$.priceToEarnings").value(10))
                .andExpect(jsonPath("$.priceToBook").value(2))
                .andExpect(jsonPath("$.dividendYield.percent").value(6))
                .andExpect(jsonPath("$.dividendYield.source").value("COMPANY"))
                .andExpect(jsonPath("$.company.name").value("BETA S.A."));
        UUID bond = investment(InvestmentType.FIXED_INCOME, null, "CDB Banco X", null, "80");
        getJson(token, url(bond)).andExpect(status().isOk()).andExpect(jsonPath("$.ticker").doesNotExist())
                .andExpect(jsonPath("$.investment.name").value("CDB Banco X"));
    }

    @Test
    void neverGoesBackToAnOlderReport() {
        saveFund("50", TODAY.minusMonths(5));
        assertThat(service.fund("AAAA11").orElseThrow().unitValue()).isEqualByComparingTo("100");
        saveFund("110", TODAY.minusMonths(1));
        assertThat(service.fund("AAAA11").orElseThrow().unitValue()).isEqualByComparingTo("110");
        assertThat(repository.count()).isEqualTo(1);
        // O que foi guardado antes de um campo novo existir conta como nunca buscado.
        assertThat(repository.lastCheckWith(Kind.FUND, "cnpj")).isNotNull();
        assertThat(repository.lastCheckWith(Kind.FUND, "campoNovo")).isNull();
    }
}
