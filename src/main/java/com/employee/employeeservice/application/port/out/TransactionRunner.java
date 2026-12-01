package com.employee.employeeservice.application.port.out;

import java.util.function.Supplier;

/**
 * Runs work in its own transaction: everything it writes is committed together, or nothing is.
 */
public interface TransactionRunner {

    <T> T inNewTransaction(Supplier<T> work);
}
