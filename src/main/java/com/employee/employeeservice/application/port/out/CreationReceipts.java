package com.employee.employeeservice.application.port.out;

import com.employee.employeeservice.application.port.in.CreateEmployeeCommand;
import com.employee.employeeservice.domain.model.Employee;

import java.util.UUID;

/**
 * Remembers the answer given to each creation requestId, so a retry gets that answer instead of a duplicate.
 */
public interface CreationReceipts {

    /**
     * Finds or opens the receipt of the request and keeps it locked until the transaction ends,
     * so concurrent requests with the same requestId wait for each other.
     */
    Receipt lock(UUID requestId, CreateEmployeeCommand command);

    /** Stores the created employee as the answer for the request. */
    void complete(UUID requestId, CreateEmployeeCommand command, Employee employee);

    record Receipt(Status status, Employee answer) {

        public enum Status {
            /** First use of the requestId, or a receipt that already expired. */
            OPEN,
            /** Same requestId and same data: the stored answer is returned again. */
            ANSWERED,
            /** Same requestId with different data. */
            OTHER_PAYLOAD
        }

        public static Receipt open() {
            return new Receipt(Status.OPEN, null);
        }

        public static Receipt answered(Employee employee) {
            return new Receipt(Status.ANSWERED, employee);
        }

        public static Receipt otherPayload() {
            return new Receipt(Status.OTHER_PAYLOAD, null);
        }
    }
}
