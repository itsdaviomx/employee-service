package com.employee.employeeservice.application.exception;

public class RequestIdConflictException extends RuntimeException {

    public RequestIdConflictException() {
        super("This requestId was already used with different employee data");
    }
}
