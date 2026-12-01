package com.employee.employeeservice.controller;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class EmployeeSearchIntegrationTest extends EmployeeBatchHttpSupport {

    @Test
    void shouldMatchAnyNameFieldIgnoringCaseAndIncludeInactiveEmployees() throws Exception {
        JsonNode created = submit(201,
                employee("Mariana"),
                employee("Eva").put("middleName", "Maria").put("active", false),
                employee("Luis").put("maternalLastName", "Ramirez"),
                employee("Pedro"));

        assertThat(searchIds("MARI")).containsExactly(idAt(created, 0), idAt(created, 1));
        assertThat(searchIds("rez")).containsExactly(idAt(created, 2));
        assertThat(searchIds("garc")).hasSize(4);
    }

    @Test
    void shouldTreatLikeWildcardsAsLiteralCharacters() throws Exception {
        JsonNode created = submit(201, employee("Ana"), employee("Ana_Luisa"));

        assertThat(searchIds("_")).containsExactly(idAt(created, 1));
        assertThat(searchIds("%")).isEmpty();
    }

    @Test
    void shouldPageFilteredEmployeesInIdOrder() throws Exception {
        JsonNode created = submit(201, employee(job), employee("Unrelated"),
                employee("Ana").put("middleName", job).put("active", false), employee(job));

        mvc.perform(get("/v1/employees/search").param("name", " " + job + " ").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].id").value(equalTo(idAt(created, 0)), Long.class))
                .andExpect(jsonPath("$[1].id").value(equalTo(idAt(created, 2)), Long.class));
        mvc.perform(get("/v1/employees/search").param("name", job).param("page", "1").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(equalTo(idAt(created, 3)), Long.class));
        mvc.perform(get("/v1/employees/search").param("name", job).param("page", "2").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    private List<Long> searchIds(String name) throws Exception {
        String response = mvc.perform(get("/v1/employees/search").param("name", name))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        List<Long> ids = new ArrayList<>();
        for (JsonNode employee : json.readTree(response)) {
            if (job.equals(employee.path("jobTitle").asText())) {
                ids.add(employee.path("id").asLong());
            }
        }
        return ids;
    }

    private static long idAt(JsonNode created, int index) {
        return created.get(index).path("employee").path("id").asLong();
    }
}
