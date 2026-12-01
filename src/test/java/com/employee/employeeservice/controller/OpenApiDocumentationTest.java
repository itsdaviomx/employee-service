package com.employee.employeeservice.controller;

import com.employee.employeeservice.dto.EmployeeResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasKey;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class OpenApiDocumentationTest {

    private static final String ERROR_SCHEMA = "#/components/schemas/ErrorResponse";

    @Autowired
    private MockMvc mvc;

    @Test
    void shouldPublishAllSixEndpoints() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.info.title").value("Employee Service API"))
                .andExpect(jsonPath("$.components.securitySchemes.basicAuth.scheme").value("basic"))
                .andExpect(jsonPath("$.paths['/v1/employees']", hasKey("get")))
                .andExpect(jsonPath("$.paths['/v1/employees']", hasKey("post")))
                .andExpect(jsonPath("$.paths['/v1/employees/{id}']", hasKey("get")))
                .andExpect(jsonPath("$.paths['/v1/employees/{id}']", hasKey("put")))
                .andExpect(jsonPath("$.paths['/v1/employees/{id}']", hasKey("delete")))
                .andExpect(jsonPath("$.paths['/v1/employees'].get.parameters[*].name",
                        containsInAnyOrder("page", "size")))
                .andExpect(jsonPath("$.paths['/v1/employees/search'].get.parameters[*].name",
                        containsInAnyOrder("name", "page", "size")));
    }

    @Test
    void shouldPublishTheEmployeeRoutesOnlyUnderV1() throws Exception {
        String spec = mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        List<String> paths = new ArrayList<>();
        json.readTree(spec).path("paths").fieldNames().forEachRemaining(paths::add);

        assertThat(paths).containsExactlyInAnyOrder(
                "/v1/employees", "/v1/employees/{id}", "/v1/employees/search");
    }

    @Test
    void shouldDocumentStatusCodesAndErrorBodies() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(jsonPath("$.paths['/v1/employees'].post.responses", hasKey("201")))
                .andExpect(jsonPath("$.paths['/v1/employees'].post.responses", hasKey("413")))
                .andExpect(jsonPath("$.paths['/v1/employees'].post.responses", hasKey("503")))
                .andExpect(jsonPath("$.paths['/v1/employees/{id}'].put.responses", hasKey("409")))
                .andExpect(jsonPath("$.paths['/v1/employees/{id}'].delete.responses", hasKey("204")))
                .andExpect(jsonPath("$.paths['/v1/employees/{id}'].put.responses['404'].content['application/json'].schema.$ref")
                        .value(ERROR_SCHEMA))
                .andExpect(jsonPath("$.paths['/v1/employees/search'].get.responses['400'].content['application/json'].schema.$ref")
                        .value(ERROR_SCHEMA));
    }

    @Test
    void shouldDescribeTheBatchItemsAndTheDateFormat() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(jsonPath("$.components.schemas.CreateEmployeesRequest.properties.employees.maxItems").value(100))
                .andExpect(jsonPath("$.components.schemas.CreateEmployeesRequest.properties.employees.items.$ref")
                        .value("#/components/schemas/CreateEmployeeRequest"))
                .andExpect(jsonPath("$.components.schemas.CreateEmployeeRequest.properties.birthDate.example")
                        .value("14-03-1995"))
                .andExpect(jsonPath("$.components.schemas.EmployeeResponse.properties.birthDate.example")
                        .value("14-03-1995"));
    }

    @Autowired private ObjectMapper json;

    @Test
    void creationTimestampMatchesTheDocumentedLocalDateTime() throws Exception {
        String spec = mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        var schema = json.readTree(spec).at("/components/schemas/EmployeeResponse/properties/createdAt");
        assertThat(schema.path("type").asText()).isEqualTo("string");
        assertThat(schema.has("format")).isFalse();
        LocalDateTime local = LocalDateTime.of(2026, 1, 15, 10, 30, 0, 123456000);
        EmployeeResponse employee = new EmployeeResponse(7L, "Ana", null, "Ruiz", null, 30, "F",
                LocalDate.of(1995, 3, 14), "Engineer", local, true);
        String value = json.readTree(json.writeValueAsBytes(employee)).path("createdAt").asText();
        assertThat(value).matches(schema.path("pattern").asText());
        assertThat(LocalDateTime.parse(value)).isEqualTo(local);
    }

    @Test
    void shouldServeTheSwaggerUi() throws Exception {
        mvc.perform(get("/swagger-ui.html"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/swagger-ui/index.html"));

        // Static resource mappings are disabled; the UI must still be served by springdoc.
        mvc.perform(get("/swagger-ui/index.html"))
                .andExpect(status().isOk());
    }
}
