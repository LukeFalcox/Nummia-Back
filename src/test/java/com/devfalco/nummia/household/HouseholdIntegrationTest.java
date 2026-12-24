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
}
