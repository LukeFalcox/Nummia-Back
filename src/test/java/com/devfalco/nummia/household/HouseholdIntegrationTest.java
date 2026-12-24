package com.devfalco.nummia.household;

import com.devfalco.nummia.billing.BillingCycle;
import com.devfalco.nummia.billing.Subscription;
import com.devfalco.nummia.billing.SubscriptionRepository;
import com.devfalco.nummia.billing.SubscriptionStatus;
import com.devfalco.nummia.support.IntegrationTest;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDate;
import java.util.UUID;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class HouseholdIntegrationTest extends IntegrationTest {

    @Autowired
    SubscriptionRepository subscriptions;

    private String me(String token, String path) throws Exception {
        return JsonPath.read(getJson(token, "/api/users/me").andReturn().getResponse().getContentAsString(), path);
    }

    private void makePremium(String token) throws Exception {
        Subscription s = new Subscription();
        s.setUserId(UUID.fromString(me(token, "$.id")));
        s.setBillingCycle(BillingCycle.MONTHLY);
        s.setStatus(SubscriptionStatus.ACTIVE);
        s.setCurrentPeriodEnd(LocalDate.now().plusDays(20));
        subscriptions.save(s);
    }

    private String inviteToken(String ownerToken, String email) throws Exception {
        String body = postJson(ownerToken, "/api/household/invites", """
                {"email":"%s"}""".formatted(email))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String link = JsonPath.read(body, "$.link");
        return link.substring(link.lastIndexOf('/') + 1);
    }

    @Test
    void freePlanInvitesOnePerson() throws Exception {
        String owner = registerUser();
        getJson(owner, "/api/household")
                .andExpect(jsonPath("$.premium").value(false))
                .andExpect(jsonPath("$.maxMembers").value(2));
        String member = registerUser();
        String token = inviteToken(owner, me(member, "$.email"));

        // o convite pendente já ocupa a vaga
        inviteIsOverTheFreeLimit(owner);
        // convidar de novo o mesmo e-mail só troca o convite
        token = inviteToken(owner, me(member, "$.email"));

        postJson(member, "/api/household/invites/token/" + token + "/accept", "{}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.people.length()").value(2));
        inviteIsOverTheFreeLimit(owner);

        // com o Premium, cabem mais pessoas
        makePremium(owner);
        getJson(owner, "/api/household").andExpect(jsonPath("$.maxMembers").value(4));
        inviteToken(owner, "outra@nummia.test");
    }

    private void inviteIsOverTheFreeLimit(String owner) throws Exception {
        postJson(owner, "/api/household/invites", """
                {"email":"alguem@nummia.test"}""")
                .andExpect(status().isPaymentRequired())
                .andExpect(jsonPath("$.limit").value("HOUSEHOLD"));
    }

    @Test
    void invitesPerDayAreLimited() throws Exception {
        String owner = registerUser();
        for (int i = 0; i < HouseholdService.MAX_INVITES_PER_DAY; i++) {
            inviteToken(owner, "repetido@nummia.test");
        }
        postJson(owner, "/api/household/invites", """
                {"email":"repetido@nummia.test"}""").andExpect(status().isTooManyRequests());
    }

    @Test
    void memberSharesTheOwnersDataUntilLeaving() throws Exception {
        String owner = registerUser();
        makePremium(owner);
        String ownerAccount = createAccount(owner, "Conta da casa", "1000");

        String member = registerUser();
        String memberEmail = me(member, "$.email");
        createAccount(member, "Conta pessoal", "50");

        // outro usuário não pode usar o convite
        String token = inviteToken(owner, memberEmail.toUpperCase());
        String stranger = registerUser();
        postJson(stranger, "/api/household/invites/token/" + token + "/accept", "{}")
                .andExpect(status().isUnprocessableEntity());

        getJson(member, "/api/household/invites/token/" + token)
                .andExpect(jsonPath("$.emailMatches").value(true))
                .andExpect(jsonPath("$.hasOwnData").value(true));
        postJson(member, "/api/household/invites/token/" + token + "/accept", "{}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("MEMBER"))
                .andExpect(jsonPath("$.people.length()").value(2));
        // convite é de uso único
        postJson(member, "/api/household/invites/token/" + token + "/accept", "{}")
                .andExpect(status().isUnprocessableEntity());

        // o membro vê e lança nas contas do dono
        getJson(member, "/api/accounts")
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].name").value("Conta da casa"));
        String food = categoryId(member, "EXPENSE", "Alimentação");
        String memberId = me(member, "$.id");
        postJson(member, "/api/transactions", """
                {"type":"EXPENSE","amount":100,"description":"Mercado","date":"%s","accountId":"%s","categoryId":"%s"}"""
                .formatted(LocalDate.now(), ownerAccount, food))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.createdBy").value(memberId));
        getJson(owner, "/api/accounts/" + ownerAccount).andExpect(jsonPath("$.currentBalance").value(900));
        getJson(owner, "/api/household")
                .andExpect(jsonPath("$.role").value("OWNER"))
                .andExpect(jsonPath("$.people[1].email").value(memberEmail));

        // membro não convida
        postJson(member, "/api/household/invites", """
                {"email":"x@nummia.test"}""").andExpect(status().isUnprocessableEntity());

        // ao sair, volta a ver os próprios dados
        postJson(member, "/api/household/leave", "{}").andExpect(status().isNoContent());
        getJson(member, "/api/accounts").andExpect(jsonPath("$[0].name").value("Conta pessoal"));
        getJson(member, "/api/household").andExpect(jsonPath("$.role").value("NONE"));
    }

    @Test
    void ownerRemovesMemberAndLimitIsEnforced() throws Exception {
        String owner = registerUser();
        makePremium(owner);
        String member = registerUser();
        String token = inviteToken(owner, me(member, "$.email"));
        postJson(member, "/api/household/invites/token/" + token + "/accept", "{}").andExpect(status().isOk());
        inviteToken(owner, "b@nummia.test");
        inviteToken(owner, "c@nummia.test");
        // dono + 1 membro + 2 convites = 4 pessoas
        postJson(owner, "/api/household/invites", """
                {"email":"d@nummia.test"}""").andExpect(status().isUnprocessableEntity());
        // convidar de novo o mesmo e-mail só troca o convite
        inviteToken(owner, "c@nummia.test");

        deleteReq(owner, "/api/household/members/" + me(member, "$.id")).andExpect(status().isNoContent());
        getJson(member, "/api/household").andExpect(jsonPath("$.role").value("NONE"));
    }

    /** Dono e uma convidada na mesma conta família: [token do dono, token da convidada]. */
    private String[] couple() throws Exception {
        String owner = registerUser();
        String member = registerUser();
        String token = inviteToken(owner, me(member, "$.email"));
        postJson(member, "/api/household/invites/token/" + token + "/accept", "{}").andExpect(status().isOk());
        return new String[]{owner, member};
    }

    private String expense(String token, String account, String category, int amount, String extra) throws Exception {
        String body = postJson(token, "/api/transactions", """
                {"type":"EXPENSE","amount":%d,"description":"Gasto %d","date":"%s","accountId":"%s","categoryId":"%s"%s}"""
                .formatted(amount, amount, LocalDate.now(), account, category, extra))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    @Test
    void separatesExpensesByPerson() throws Exception {
        String[] c = couple();
        String owner = c[0], member = c[1];
        String ownerId = me(owner, "$.id"), memberId = me(member, "$.id");
        String account = createAccount(owner, "Conta do dono", "1000");
        String memberAccount = createAccount(member, "Conta dela", "300");
        String food = categoryId(owner, "EXPENSE", "Alimentação");

        expense(owner, account, food, 100, "");
        String hers = expense(member, account, food, 30, "");
        expense(owner, account, food, 7, ",\"person\":\"SHARED\"");
        // o dono lança um gasto que é da outra pessoa, em 2 parcelas
        expense(owner, account, food, 20, ",\"installments\":2,\"person\":\"" + memberId + "\"");

        getJson(owner, "/api/transactions?to=" + LocalDate.now()).andExpect(jsonPath("$.totalElements").value(4));
        getJson(owner, "/api/transactions?person=" + ownerId)
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].personId").value(ownerId));
        getJson(owner, "/api/transactions?person=" + memberId).andExpect(jsonPath("$.totalElements").value(3));
        getJson(owner, "/api/transactions?person=SHARED")
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].personId").doesNotExist());
        getJson(owner, "/api/transactions?person=abc").andExpect(status().isBadRequest());

        // relatórios e painel
        getJson(member, "/api/analysis/summary").andExpect(jsonPath("$.expense").value(147));
        getJson(member, "/api/analysis/summary?person=" + memberId)
                .andExpect(jsonPath("$.expense").value(40))
                .andExpect(jsonPath("$.totalBalance").value(300))
                .andExpect(jsonPath("$.expensesByCategory[0].total").value(40));
        getJson(member, "/api/analysis/comparison?person=" + ownerId)
                .andExpect(jsonPath("$.currentExpense").value(100))
                .andExpect(jsonPath("$.categories.length()").value(1));
        getJson(member, "/api/analysis/evolution?months=1&person=SHARED").andExpect(jsonPath("$[0].expense").value(7));
        getJson(owner, "/api/dashboard?person=" + memberId)
                .andExpect(jsonPath("$.summary.expense").value(40))
                .andExpect(jsonPath("$.accounts.length()").value(1))
                .andExpect(jsonPath("$.accounts[0].id").value(memberAccount))
                .andExpect(jsonPath("$.recentTransactions.length()").value(2));

        // fora do padrão: 100 é alto só na média dela, não na do dono
        for (int i = 1; i <= 3; i++) {
            String date = LocalDate.now().withDayOfMonth(1).minusMonths(i).toString();
            createTransaction(member, "EXPENSE", "10", date, account, food);
            createTransaction(owner, "EXPENSE", "100", date, account, food);
        }
        String big = createTransaction(member, "EXPENSE", "100", LocalDate.now().toString(), account, food);
        getJson(owner, "/api/analysis/anomalies?person=" + memberId)
                .andExpect(jsonPath("$[?(@.transactionId == '%s')]".formatted(big)).exists());
        getJson(owner, "/api/analysis/anomalies?person=" + ownerId).andExpect(jsonPath("$.length()").value(0));

        // editar sem dizer a pessoa não muda de quem é; dizendo, muda
        String edit = """
                {"type":"EXPENSE","amount":30,"description":"Padaria","date":"%s","accountId":"%s","categoryId":"%s"%s}""";
        putJson(owner, "/api/transactions/" + hers, edit.formatted(LocalDate.now(), account, food, ""))
                .andExpect(jsonPath("$.personId").value(memberId));
        putJson(owner, "/api/transactions/" + hers,
                edit.formatted(LocalDate.now(), account, food, ",\"person\":\"SHARED\""))
                .andExpect(jsonPath("$.personId").doesNotExist())
                .andExpect(jsonPath("$.createdBy").value(memberId));

        // CSV diz de quem é
        String csv = getJson(owner, "/api/transactions/export?person=" + ownerId)
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        org.assertj.core.api.Assertions.assertThat(csv).contains(";De quem").contains(";Teste").doesNotContain("Da casa");

        // alguém de fora não pode ser escolhido
        postJson(owner, "/api/transactions", """
                {"type":"EXPENSE","amount":1,"description":"x","date":"%s","accountId":"%s","categoryId":"%s","person":"%s"}"""
                .formatted(LocalDate.now(), account, food, me(registerUser(), "$.id")))
                .andExpect(status().isUnprocessableEntity());

        // quem saiu continua dono do que já era dele: dá para editar sem trocar a pessoa
        String kept = expense(member, account, food, 5, "");
        postJson(member, "/api/household/leave", "{}").andExpect(status().isNoContent());
        putJson(owner, "/api/transactions/" + kept,
                edit.formatted(LocalDate.now(), account, food, ",\"person\":\"" + memberId + "\""))
                .andExpect(status().isOk()).andExpect(jsonPath("$.personId").value(memberId));
    }

    @Test
    void separatesAccountsBillsAndImportsByPerson() throws Exception {
        String[] c = couple();
        String owner = c[0], member = c[1];
        String ownerId = me(owner, "$.id"), memberId = me(member, "$.id");
        String account = createAccount(owner, "Conta do dono", "1000");
        String card = JsonPath.read(postJson(owner, "/api/accounts", """
                {"name":"Cartão dela","type":"CREDIT_CARD","closingDay":5,"dueDay":12,"person":"%s"}""".formatted(memberId))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.personId").value(memberId))
                .andReturn().getResponse().getContentAsString(), "$.id");
        getJson(owner, "/api/accounts?person=" + memberId)
                .andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].id").value(card));
        getJson(owner, "/api/accounts").andExpect(jsonPath("$.length()").value(2));

        // importar a fatura do cartão dela conta como gasto dela, mesmo quando é o dono que importa
        String food = categoryId(owner, "EXPENSE", "Alimentação");
        postJson(owner, "/api/transactions/import", """
                {"accountId":"%s","items":[{"date":"%s","description":"Loja","amount":50,"type":"EXPENSE","categoryId":"%s"}]}"""
                .formatted(card, LocalDate.now(), food)).andExpect(status().is2xxSuccessful());
        getJson(owner, "/api/transactions?person=" + memberId)
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].createdBy").value(ownerId));

        String bill = """
                {"type":"EXPENSE","amount":%d,"description":"%s","dueDate":"%s","categoryId":"%s","monthly":true%s}""";
        postJson(owner, "/api/bills", bill.formatted(80, "Internet", LocalDate.now(), food, ""))
                .andExpect(jsonPath("$.personId").value(ownerId));
        String rent = JsonPath.read(postJson(owner, "/api/bills",
                bill.formatted(900, "Aluguel", LocalDate.now(), food, ",\"person\":\"SHARED\""))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
        getJson(member, "/api/bills?person=" + ownerId)
                .andExpect(jsonPath("$.bills.length()").value(1)).andExpect(jsonPath("$.summary.toPay").value(80));
        getJson(member, "/api/bills").andExpect(jsonPath("$.summary.toPay").value(980));

        // pagar uma conta da casa vira gasto da casa, e a do mês seguinte também é da casa
        postJson(member, "/api/bills/" + rent + "/pay", """
                {"accountId":"%s"}""".formatted(account)).andExpect(status().isOk());
        getJson(owner, "/api/transactions?person=SHARED")
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].description").value("Aluguel"));
        getJson(owner, "/api/bills?person=SHARED&month=" + java.time.YearMonth.now().plusMonths(1))
                .andExpect(jsonPath("$.bills[0].description").value("Aluguel"));
    }
}
