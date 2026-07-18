package com.casestudy.invoiceapp.prapp;

/** Thrown when pr-app cannot be reached or responds with an unexpected error. */
public class PrAppUnavailableException extends RuntimeException {
    public PrAppUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}