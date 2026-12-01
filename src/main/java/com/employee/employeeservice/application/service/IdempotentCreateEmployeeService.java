package com.employee.employeeservice.application.service;

import com.employee.employeeservice.application.exception.RequestIdConflictException;
import com.employee.employeeservice.application.port.in.CreateEmployeeCommand;
import com.employee.employeeservice.application.port.out.CreationReceipts;
import com.employee.employeeservice.application.port.out.CreationReceipts.Receipt;
import com.employee.employeeservice.application.port.out.TransactionRunner;
import com.employee.employeeservice.domain.model.Employee;
import lombok.RequiredArgsConstructor;

import java.util.UUID;

/**
 * Creates an employee at most once per requestId. A retry with the same data gets the first answer back,
 * and the same requestId with other data is rejected. Without a requestId, every call creates.
 */
@RequiredArgsConstructor
public class IdempotentCreateEmployeeService {

    public record Outcome(Employee employee, boolean replayed) {}

    private final CreateEmployeeService createEmployeeService;
    private final CreationReceipts receipts;
    private final TransactionRunner transactions;

    public Outcome execute(UUID requestId, CreateEmployeeCommand command) {
        // The receipt and the employee are saved together, so a failure never leaves one without the other.
        return transactions.inNewTransaction(() -> requestId == null
                ? new Outcome(createEmployeeService.execute(command), false)
                : createOnce(requestId, command));
    }

    private Outcome createOnce(UUID requestId, CreateEmployeeCommand command) {
        Receipt receipt = receipts.lock(requestId, command);
        return switch (receipt.status()) {
            case OTHER_PAYLOAD -> throw new RequestIdConflictException();
            case ANSWERED -> new Outcome(receipt.answer(), true);
            case OPEN -> {
                Employee employee = createEmployeeService.execute(command);
                receipts.complete(requestId, command, employee);
                yield new Outcome(employee, false);
            }
        };
    }
}
