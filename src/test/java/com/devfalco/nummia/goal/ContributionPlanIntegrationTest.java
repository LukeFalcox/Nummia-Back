package com.devfalco.nummia.goal;

import com.devfalco.nummia.support.IntegrationTest;
import org.junit.jupiter.api.Test;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ContributionPlanIntegrationTest extends IntegrationTest {

    private static final String URL = "/api/contribution-plans";

    @Test
    void savesAndReplacesTheMonthKeepingTheOrder() throws Exception {
        String token = registerUser();
        putJson(token, URL + "/2027-02", """
                {"totalAmount":1000,"items":[]}""").andExpect(status().isOk());
        putJson(token, URL + "/2027-01", """
                {"totalAmount":5000,"note":" Primeiro mês ","items":[
                  {"name":"Tesouro Selic","amount":3000,"annualRate":13.75,"investedAmount":2900.5},
                  {"name":"FIIs","amount":1500},
                  {"name":"","amount":500,"annualRate":0}]}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.month").value("2027-01"));

        getJson(token, URL)
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].month").value("2027-01"))
                .andExpect(jsonPath("$[0].note").value("Primeiro mês"))
                .andExpect(jsonPath("$[0].items.length()").value(3))
                .andExpect(jsonPath("$[0].items[0].investedAmount").value(2900.5))
                .andExpect(jsonPath("$[0].items[1].name").value("FIIs"))
                .andExpect(jsonPath("$[0].items[1].annualRate").doesNotExist())
                .andExpect(jsonPath("$[0].items[1].investedAmount").doesNotExist())
                .andExpect(jsonPath("$[1].month").value("2027-02"));

        // gravar de novo troca tudo: itens removidos somem e a ordem nova vale
        putJson(token, URL + "/2027-01", """
                {"totalAmount":4000,"items":[
                  {"name":"FIIs","amount":1500},
                  {"name":"Tesouro Selic","amount":2500,"annualRate":13.75}]}""").andExpect(status().isOk());
        getJson(token, URL)
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].totalAmount").value(4000))
                .andExpect(jsonPath("$[0].note").doesNotExist())
                .andExpect(jsonPath("$[0].items.length()").value(2))
                .andExpect(jsonPath("$[0].items[0].name").value("FIIs"));
    }

    @Test
    void eachPersonSeesOnlyTheirOwn() throws Exception {
        putJson(registerUser(), URL + "/2027-01", """
                {"totalAmount":5000,"items":[]}""").andExpect(status().isOk());
        getJson(registerUser(), URL).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        getJson(null, URL).andExpect(status().isUnauthorized());
    }

    @Test
    void rejectsInvalidValues() throws Exception {
        String token = registerUser();
        putJson(token, URL + "/2027-13", """
                {"totalAmount":1,"items":[]}""").andExpect(status().isBadRequest());
        putJson(token, URL + "/1900-01", """
                {"totalAmount":1,"items":[]}""").andExpect(status().isUnprocessableContent());
        putJson(token, URL + "/2027-01", """
                {"totalAmount":-1,"items":[]}""").andExpect(status().isBadRequest());
        putJson(token, URL + "/2027-01", """
                {"totalAmount":1,"items":[{"name":"CDB","amount":1,"annualRate":101}]}""")
                .andExpect(status().isBadRequest());
        getJson(token, URL).andExpect(jsonPath("$.length()").value(0));
    }
}
