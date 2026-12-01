package com.employee.employeeservice.infrastructure.idempotency;

import com.employee.employeeservice.application.port.in.CreateEmployeeCommand;
import com.employee.employeeservice.application.port.out.CreationReceipts.Receipt;
import com.employee.employeeservice.application.port.out.CreationReceipts.Receipt.Status;
import com.employee.employeeservice.domain.model.Employee;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import java.sql.ResultSet;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class JdbcCreationReceiptsTest {

    private static final LocalDate BIRTH_DATE = LocalDate.of(2000, 1, 1);
    private static final CreateEmployeeCommand COMMAND = new CreateEmployeeCommand(
            "Eva", null, "Ruiz", null, "F", BIRTH_DATE, null, "Engineer", true);

    private final UUID key = UUID.randomUUID();
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final ResultSet row = mock(ResultSet.class);
    private final JdbcCreationReceipts receipts =
            new JdbcCreationReceipts(jdbc, new ObjectMapper().findAndRegisterModules());

    @BeforeEach
    void returnTheMockedRowWhenLocking() throws Exception {
        when(jdbc.queryForObject(contains("FOR UPDATE"), ArgumentMatchers.<RowMapper<Object>>any(), eq(key.toString())))
                .thenAnswer(call -> call.<RowMapper<?>>getArgument(1).mapRow(row, 0));
    }

    @Test
    void expiredReceiptWithAnotherPayloadOpensANewCreationBeforePhysicalPurge() throws Exception {
        when(row.getString("payload_hash")).thenReturn("previous-hash");
        when(row.getString("response_json")).thenReturn("{}");
        when(row.getBoolean("expired")).thenReturn(true);

        assertThat(receipts.lock(key, COMMAND).status()).isEqualTo(Status.OPEN);
    }

    @Test
    void anotherPayloadWithinTheWindowIsReported() throws Exception {
        when(row.getString("payload_hash")).thenReturn("previous-hash");
        when(row.getBoolean("expired")).thenReturn(false);

        assertThat(receipts.lock(key, COMMAND).status()).isEqualTo(Status.OTHER_PAYLOAD);
    }

    // Receipts last 24 hours, so the first retries after an upgrade find answers saved by the previous version.
    @Test
    void readsAnAnswerSavedByTheApiResponseFormatOfVersion200() throws Exception {
        String[] storedHash = new String[1];
        when(jdbc.update(contains("INSERT"), eq(key.toString()), anyString())).thenAnswer(call -> {
            storedHash[0] = call.getArgument(2);
            return 1;
        });
        when(row.getString("payload_hash")).thenAnswer(call -> storedHash[0]);
        when(row.getString("response_json")).thenReturn("""
                {"active":true,"age":26,"birthDate":"01-01-2000","createdAt":"2026-01-15T10:30:00.123456",
                 "firstName":"Eva","id":12,"jobTitle":"Engineer","maternalLastName":null,
                 "middleName":null,"paternalLastName":"Ruiz","sex":"F"}""");
        when(row.getBoolean("expired")).thenReturn(false);

        Receipt receipt = receipts.lock(key, COMMAND);

        assertThat(receipt.status()).isEqualTo(Status.ANSWERED);
        assertThat(receipt.answer().getId()).isEqualTo(12L);
        assertThat(receipt.answer().getBirthDate()).isEqualTo(BIRTH_DATE);
        assertThat(receipt.answer().getCreatedAt()).isEqualTo(LocalDateTime.of(2026, 1, 15, 10, 30, 0, 123_456_000));
    }

    @Test
    void completingStoresTheEmployeeAsTheAnswer() {
        Employee eva = new Employee(12L, "Eva", null, "Ruiz", null, "F", BIRTH_DATE, "Engineer",
                LocalDateTime.now(), true);

        receipts.complete(key, COMMAND, eva);

        verify(jdbc).update(contains("created_at = CURRENT_TIMESTAMP(6)"), anyString(),
                contains("\"id\":12"), eq(key.toString()));
    }
}
