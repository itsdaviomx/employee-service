package com.employee.employeeservice.infrastructure.idempotency;

import com.employee.employeeservice.application.port.in.CreateEmployeeCommand;
import com.employee.employeeservice.application.port.out.CreationReceipts;
import com.employee.employeeservice.domain.model.Employee;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.UUID;

import static com.employee.employeeservice.infrastructure.idempotency.ReceiptRetention.EXPIRED;

/**
 * Keeps the receipts in MySQL. The row lock taken by {@link #lock} lasts until the caller's transaction ends.
 */
@Repository
public class JdbcCreationReceipts implements CreationReceipts {

    private record Row(String payloadHash, String answerJson, boolean expired) {}

    /** Stored answer. Its fields and date format match the API response, so receipts saved by 2.0.0 still read. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record StoredEmployee(Long id, String firstName, String middleName, String paternalLastName,
                          String maternalLastName, String sex,
                          @JsonFormat(pattern = "dd-MM-yyyy") LocalDate birthDate,
                          String jobTitle, LocalDateTime createdAt, boolean active) {

        static StoredEmployee from(Employee employee) {
            return new StoredEmployee(employee.getId(), employee.getFirstName(), employee.getMiddleName(),
                    employee.getPaternalLastName(), employee.getMaternalLastName(), employee.getSex(),
                    employee.getBirthDate(), employee.getJobTitle(), employee.getCreatedAt(), employee.isActive());
        }

        Employee toEmployee() {
            return Employee.restore(id, firstName, middleName, paternalLastName, maternalLastName, sex,
                    birthDate, jobTitle, createdAt, active);
        }
    }

    private final JdbcTemplate jdbc;
    private final ObjectMapper json;

    public JdbcCreationReceipts(JdbcTemplate jdbc, ObjectMapper json) {
        this.jdbc = jdbc;
        this.json = json.copy().configure(MapperFeature.SORT_PROPERTIES_ALPHABETICALLY, true);
    }

    @Override
    public Receipt lock(UUID requestId, CreateEmployeeCommand command) {
        String key = requestId.toString();
        String hash = hash(command);

        // This upsert serializes requests for the same key, including first use.
        jdbc.update("""
                INSERT INTO employee_creation_receipts (request_id, payload_hash)
                VALUES (?, ?)
                ON DUPLICATE KEY UPDATE request_id = request_id
                """, key, hash);

        Row row = jdbc.queryForObject("""
                SELECT payload_hash, response_json, %s AS expired
                FROM employee_creation_receipts WHERE request_id = ? FOR UPDATE
                """.formatted(EXPIRED), (result, number) -> new Row(
                        result.getString("payload_hash"), result.getString("response_json"),
                        result.getBoolean("expired")), key);

        if (row.expired()) {
            return Receipt.open();
        }
        if (!hash.equals(row.payloadHash())) {
            return Receipt.otherPayload();
        }
        if (row.answerJson() == null) {
            return Receipt.open();
        }
        return Receipt.answered(read(row.answerJson()));
    }

    @Override
    public void complete(UUID requestId, CreateEmployeeCommand command, Employee employee) {
        jdbc.update("""
                UPDATE employee_creation_receipts
                SET payload_hash = ?, response_json = ?, created_at = CURRENT_TIMESTAMP(6)
                WHERE request_id = ?
                """, hash(command), write(StoredEmployee.from(employee)), requestId.toString());
    }

    private String hash(CreateEmployeeCommand command) {
        try {
            byte[] payload = json.writeValueAsBytes(command);
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(payload));
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Cannot encode the employee creation request", exception);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    private String write(StoredEmployee employee) {
        try {
            return json.writeValueAsString(employee);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Cannot encode employee creation receipt", exception);
        }
    }

    private Employee read(String answerJson) {
        try {
            return json.readValue(answerJson, StoredEmployee.class).toEmployee();
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Cannot read employee creation receipt", exception);
        }
    }
}
