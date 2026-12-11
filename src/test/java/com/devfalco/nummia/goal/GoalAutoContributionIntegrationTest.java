package com.devfalco.nummia.goal;

import com.devfalco.nummia.support.IntegrationTest;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class GoalAutoContributionIntegrationTest extends IntegrationTest {

    @Autowired
    GoalRepository goals;

    @Autowired
    GoalAutoContributionScheduler scheduler;

    @Test
    void firstDateIsThisMonthIfTheDayHasNotPassed() {
        assertThat(GoalService.firstAutoDate(LocalDate.of(2027, 1, 10), 5)).isEqualTo(LocalDate.of(2027, 2, 5));
        assertThat(GoalService.firstAutoDate(LocalDate.of(2027, 1, 5), 5)).isEqualTo(LocalDate.of(2027, 1, 5));
        assertThat(GoalService.firstAutoDate(LocalDate.of(2027, 2, 10), 31)).isEqualTo(LocalDate.of(2027, 2, 28));
    }

    @Test
    void contributesEveryMonthWithoutPassingTheTargetAndStops() throws Exception {
        String token = registerUser();
        int day = LocalDate.now().getDayOfMonth();
        String body = postJson(token, "/api/goals", """
                {"name":"Reserva","targetAmount":500,"autoAmount":200,"autoDay":%d}""".formatted(day))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.autoAmount").value(200))
                .andExpect(jsonPath("$.autoDay").value(day))
                .andExpect(jsonPath("$.nextAutoDate").value(LocalDate.now().toString()))
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(body, "$.id");

        // simula a API parada por 2 meses: o próximo aporte ficou para trás
        Goal g = goals.findById(UUID.fromString(id)).orElseThrow();
        g.setNextAutoDate(LocalDate.now().minusMonths(2));
        goals.save(g);

        scheduler.run();
        scheduler.run(); // idempotente

        // 200 + 200 + 100 (só o que faltava) e a meta fica concluída, sem próximo aporte
        getJson(token, "/api/goals/" + id)
                .andExpect(jsonPath("$.currentAmount").value(500))
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.nextAutoDate").doesNotExist());
        getJson(token, "/api/goals/" + id + "/contributions")
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].note").value("Aporte automático"));
        getJson(token, "/api/notifications")
                .andExpect(jsonPath("$.content[?(@.type == 'GOAL_AUTO_CONTRIBUTION')]").isNotEmpty());
    }

    @Test
    void turningOffClearsTheSchedule() throws Exception {
        String token = registerUser();
        String body = postJson(token, "/api/goals", """
                {"name":"Viagem","targetAmount":5000,"autoAmount":300,"autoDay":5}""")
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(body, "$.id");
        putJson(token, "/api/goals/" + id, """
                {"name":"Viagem","targetAmount":5000}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.autoAmount").doesNotExist())
                .andExpect(jsonPath("$.nextAutoDate").doesNotExist());
    }
}
