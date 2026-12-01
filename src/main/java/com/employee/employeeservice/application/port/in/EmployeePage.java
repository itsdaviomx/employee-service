package com.employee.employeeservice.application.port.in;

import com.employee.employeeservice.application.exception.InvalidPaginationException;

public record EmployeePage(int number, int size) {

    public static final int DEFAULT_SIZE = 20;
    public static final int MAX_SIZE = 100;

    public EmployeePage {
        if (number < 0) {
            throw new InvalidPaginationException("Page must be zero or greater");
        }
        if (size < 1 || size > MAX_SIZE) {
            throw new InvalidPaginationException("Size must be between 1 and " + MAX_SIZE);
        }
        // JPA's setFirstResult accepts an int even though Spring Data computes a long offset.
        if ((long) number * size > Integer.MAX_VALUE) {
            throw new InvalidPaginationException("Requested page offset is too large");
        }
    }
}
