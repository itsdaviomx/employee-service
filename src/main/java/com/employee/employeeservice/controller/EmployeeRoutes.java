package com.employee.employeeservice.controller;

/**
 * Base path of the employee API. The controllers and the security rules share it,
 * so a route can never be mapped without its role rules.
 */
public final class EmployeeRoutes {

    public static final String V1 = "/v1/employees";

    private EmployeeRoutes() {}
}
