package com.employee.employeeservice.application.service;

import com.employee.employeeservice.application.exception.RequestIdConflictException;
import com.employee.employeeservice.application.port.in.CreateEmployeeCommand;
import com.employee.employeeservice.application.port.out.CreationReceipts;
import com.employee.employeeservice.application.port.out.CreationReceipts.Receipt;
import com.employee.employeeservice.application.port.out.TransactionRunner;
import com.employee.employeeservice.application.service.IdempotentCreateEmployeeService.Outcome;
import com.employee.employeeservice.domain.model.Employee;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * The idempotency rules run without Spring or a database: the ports are replaced by test doubles.
 */
@ExtendWith(MockitoExtension.class)
class IdempotentCreateEmployeeServiceTest {

    private static final UUID REQUEST_ID = UUID.fromString("0bf9286e-5898-4d13-af0b-ed441ef1d4e2");
    private static final LocalDate BIRTH_DATE = LocalDate.of(1995, 3, 14);
    private static final CreateEmployeeCommand COMMAND = new CreateEmployeeCommand(
            "Ana", null, "Garcia", null, "F", BIRTH_DATE, null, "Developer", true);
    private static final Employee ANA = new Employee(7L, "Ana", null, "Garcia", null, "F", BIRTH_DATE,
            "Developer", LocalDateTime.of(2026, 1, 15, 10, 30), true);

    @Mock
    private CreateEmployeeService createEmployeeService;

    @Mock
    private CreationReceipts receipts;

    private int transactions;
    private IdempotentCreateEmployeeService service;

    @BeforeEach
    void setUp() {
        TransactionRunner countingRunner = new TransactionRunner() {
            @Override
            public <T> T inNewTransaction(Supplier<T> work) {
                transactions++;
                return work.get();
            }
        };
        service = new IdempotentCreateEmployeeService(createEmployeeService, receipts, countingRunner);
    }

    @Test
    void withoutARequestIdEveryCallCreates() {
        when(createEmployeeService.execute(COMMAND)).thenReturn(ANA);

        Outcome outcome = service.execute(null, COMMAND);

        assertThat(outcome).isEqualTo(new Outcome(ANA, false));
        assertThat(transactions).isOne();
        verifyNoInteractions(receipts);
    }

    @Test
    void firstUseCreatesAndStoresTheAnswerInOneTransaction() {
        when(receipts.lock(REQUEST_ID, COMMAND)).thenReturn(Receipt.open());
        when(createEmployeeService.execute(COMMAND)).thenReturn(ANA);

        Outcome outcome = service.execute(REQUEST_ID, COMMAND);

        assertThat(outcome).isEqualTo(new Outcome(ANA, false));
        verify(receipts).complete(REQUEST_ID, COMMAND, ANA);
        assertThat(transactions).isOne();
    }

    @Test
    void aRetryWithTheSameDataReturnsTheStoredAnswerWithoutCreating() {
        when(receipts.lock(REQUEST_ID, COMMAND)).thenReturn(Receipt.answered(ANA));

        Outcome outcome = service.execute(REQUEST_ID, COMMAND);

        assertThat(outcome).isEqualTo(new Outcome(ANA, true));
        verifyNoInteractions(createEmployeeService);
        verify(receipts, never()).complete(any(), any(), any());
    }

    @Test
    void theSameRequestIdWithOtherDataIsRejectedWithoutCreating() {
        when(receipts.lock(REQUEST_ID, COMMAND)).thenReturn(Receipt.otherPayload());

        assertThatThrownBy(() -> service.execute(REQUEST_ID, COMMAND))
                .isInstanceOf(RequestIdConflictException.class);
        verifyNoInteractions(createEmployeeService);
    }
}
