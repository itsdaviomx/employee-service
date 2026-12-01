package com.employee.employeeservice.config;

import com.employee.employeeservice.application.port.out.CreationReceipts;
import com.employee.employeeservice.application.port.out.EmployeeRepository;
import com.employee.employeeservice.application.port.out.TransactionRunner;
import com.employee.employeeservice.application.service.CreateEmployeeService;
import com.employee.employeeservice.application.service.DeleteEmployeeService;
import com.employee.employeeservice.application.service.GetEmployeeService;
import com.employee.employeeservice.application.service.IdempotentCreateEmployeeService;
import com.employee.employeeservice.application.service.ListEmployeesService;
import com.employee.employeeservice.application.service.SearchEmployeesService;
import com.employee.employeeservice.application.service.UpdateEmployeeService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class EmployeeConfiguration {

    @Bean
    public UpdateEmployeeService updateEmployeeService(EmployeeRepository employeeRepository) {
        return new UpdateEmployeeService(employeeRepository);
    }

    @Bean
    public DeleteEmployeeService deleteEmployeeService(EmployeeRepository employeeRepository) {
        return new DeleteEmployeeService(employeeRepository);
    }

    @Bean
    public SearchEmployeesService searchEmployeesService(EmployeeRepository employeeRepository) {
        return new SearchEmployeesService(employeeRepository);
    }

    @Bean
    public ListEmployeesService listEmployeesService(EmployeeRepository employeeRepository) {
        return new ListEmployeesService(employeeRepository);
    }

    @Bean
    public GetEmployeeService getEmployeeService(EmployeeRepository employeeRepository) {
        return new GetEmployeeService(employeeRepository);
    }

    @Bean
    public CreateEmployeeService createEmployeeService(EmployeeRepository employeeRepository) {
        return new CreateEmployeeService(employeeRepository);
    }

    @Bean
    public IdempotentCreateEmployeeService idempotentCreateEmployeeService(
            CreateEmployeeService createEmployeeService, CreationReceipts creationReceipts,
            TransactionRunner transactionRunner) {
        return new IdempotentCreateEmployeeService(createEmployeeService, creationReceipts, transactionRunner);
    }
}
