package com.employee.employeeservice.controller;

import com.employee.employeeservice.application.exception.InvalidPaginationException;
import com.employee.employeeservice.application.port.in.EmployeePage;
import com.employee.employeeservice.application.service.GetEmployeeService;
import com.employee.employeeservice.application.service.ListEmployeesService;
import com.employee.employeeservice.application.service.SearchEmployeesService;
import com.employee.employeeservice.domain.model.Employee;
import com.employee.employeeservice.dto.EmployeeResponse;
import com.employee.employeeservice.dto.ErrorResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigInteger;
import java.util.List;
import java.util.Optional;

@Tag(name = "Employees")
@RestController
@RequestMapping(EmployeeRoutes.V1)
@RequiredArgsConstructor
public class EmployeeQueryController {

    private static final BigInteger INT_MIN = BigInteger.valueOf(Integer.MIN_VALUE);
    private static final BigInteger INT_MAX = BigInteger.valueOf(Integer.MAX_VALUE);
    private static final String PAGE_DESCRIPTION = "Zero-based page number. Defaults to 0 when only size is supplied.";
    private static final String SIZE_DESCRIPTION = "Employees per page. Defaults to " + EmployeePage.DEFAULT_SIZE
            + " when only page is supplied.";

    private final GetEmployeeService getEmployeeService;
    private final ListEmployeesService listEmployeesService;
    private final SearchEmployeesService searchEmployeesService;

    @Operation(
            summary = "List all employees",
            description = "Returns active and inactive employees ordered by ID. Omit page and size to return all."
    )
    @ApiResponse(responseCode = "200", description = "Registered employees")
    @ApiResponse(responseCode = "400", description = "Invalid pagination parameters",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @GetMapping
    public List<EmployeeResponse> list(
            @Parameter(description = PAGE_DESCRIPTION, schema = @Schema(type = "integer", minimum = "0"))
            @RequestParam(name = "page", required = false) String page,
            @Parameter(description = SIZE_DESCRIPTION,
                    schema = @Schema(type = "integer", minimum = "1", maximum = "" + EmployeePage.MAX_SIZE))
            @RequestParam(name = "size", required = false) String size
    ) {
        List<Employee> employees = requestedPage(page, size)
                .map(listEmployeesService::execute)
                .orElseGet(listEmployeesService::execute);
        return responses(employees);
    }

    @Operation(
            summary = "Search employees by partial name",
            description = "Case-insensitive match on any name field, ordered by ID. Omit page and size to return all matches."
    )
    @ApiResponse(responseCode = "200", description = "Matching employees, or an empty array")
    @ApiResponse(responseCode = "400", description = "Invalid name or pagination parameters",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @GetMapping("/search")
    public List<EmployeeResponse> search(
            @Parameter(description = "Text contained in any name field", example = "ana")
            @RequestParam("name") String name,
            @Parameter(description = PAGE_DESCRIPTION, schema = @Schema(type = "integer", minimum = "0"))
            @RequestParam(name = "page", required = false) String page,
            @Parameter(description = SIZE_DESCRIPTION,
                    schema = @Schema(type = "integer", minimum = "1", maximum = "" + EmployeePage.MAX_SIZE))
            @RequestParam(name = "size", required = false) String size
    ) {
        List<Employee> employees = requestedPage(page, size)
                .map(window -> searchEmployeesService.execute(name, window))
                .orElseGet(() -> searchEmployeesService.execute(name));
        return responses(employees);
    }

    @Operation(summary = "Get an employee by ID")
    @ApiResponse(responseCode = "200", description = "Employee found")
    @ApiResponse(responseCode = "400", description = "ID is not a number",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Employee not found",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @GetMapping("/{id}")
    public EmployeeResponse getById(@PathVariable("id") long id) {
        return EmployeeResponse.from(getEmployeeService.execute(id));
    }

    private static List<EmployeeResponse> responses(List<Employee> employees) {
        return employees.stream().map(EmployeeResponse::from).toList();
    }

    private static Optional<EmployeePage> requestedPage(String page, String size) {
        if (page == null && size == null) {
            return Optional.empty();
        }
        return Optional.of(new EmployeePage(integerOrDefault("Page", page, 0),
                integerOrDefault("Size", size, EmployeePage.DEFAULT_SIZE)));
    }

    // A whole number outside the int range is clamped, so EmployeePage reports the rule it breaks
    // (for example "Size must be between 1 and 100") instead of a misleading "not a number".
    private static int integerOrDefault(String label, String value, int fallback) {
        if (value == null) {
            return fallback;
        }
        try {
            return new BigInteger(value).max(INT_MIN).min(INT_MAX).intValue();
        } catch (NumberFormatException ex) {
            throw new InvalidPaginationException(label + " must be a whole number");
        }
    }
}
