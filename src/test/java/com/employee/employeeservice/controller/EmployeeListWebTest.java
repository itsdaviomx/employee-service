package com.employee.employeeservice.controller;

import com.employee.employeeservice.WithAdminUser;
import com.employee.employeeservice.application.port.in.EmployeePage;
import com.employee.employeeservice.application.service.GetEmployeeService;
import com.employee.employeeservice.application.service.ListEmployeesService;
import com.employee.employeeservice.application.service.SearchEmployeesService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(EmployeeQueryController.class)
@WithAdminUser
class EmployeeListWebTest {

    @Autowired
    private MockMvc mvc;

    @MockBean
    private GetEmployeeService getEmployeeService;

    @MockBean
    private ListEmployeesService listEmployeesService;

    @MockBean
    private SearchEmployeesService searchEmployeesService;

    @Test
    void shouldReturnAnEmptyArrayWhenThereAreNoEmployees() throws Exception {
        when(listEmployeesService.execute()).thenReturn(List.of());

        mvc.perform(get("/v1/employees"))
                .andExpect(status().isOk())
                .andExpect(content().json("[]", true));
        verify(listEmployeesService).execute();
    }

    @ParameterizedTest
    @CsvSource({"page,2,2,20", "size,100,0,100"})
    void shouldDefaultOnlyTheMissingPaginationParameter(String field, String value, int page, int size) throws Exception {
        mvc.perform(get("/v1/employees").param(field, value))
                .andExpect(status().isOk())
                .andExpect(content().json("[]", true));
        verify(listEmployeesService).execute(new EmployeePage(page, size));
    }

    @ParameterizedTest
    @CsvSource({
            "page,-1,Page must be zero or greater",
            "size,0,Size must be between 1 and 100",
            "size,101,Size must be between 1 and 100",
            "page,1.5,Page must be a whole number",
            "size,'',Size must be a whole number",
            "page,2147483647,Requested page offset is too large",
            "page,99999999999,Requested page offset is too large",
            "page,-99999999999,Page must be zero or greater",
            "size,99999999999,Size must be between 1 and 100"
    })
    void shouldRejectInvalidPaginationBeforeQueryingEitherEndpoint(String field, String value, String message)
            throws Exception {
        mvc.perform(get("/v1/employees").param(field, value))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("INVALID_PARAMETER"))
                .andExpect(jsonPath("$.message").value(message));
        mvc.perform(get("/v1/employees/search").param("name", "ana").param(field, value))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("INVALID_PARAMETER"))
                .andExpect(jsonPath("$.message").value(message));
        verifyNoInteractions(listEmployeesService, searchEmployeesService);
    }
}
