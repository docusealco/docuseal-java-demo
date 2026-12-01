package com.docuseal.esignature.web;

/** Input that passed Bean Validation but breaks a rule that needs the database or DocuSeal. */
public class InvalidInputException extends RuntimeException {

  private final String field;

  public InvalidInputException(String message) {
    this(message, null);
  }

  public InvalidInputException(String message, String field) {
    super(message);
    this.field = field;
  }

  public String getField() {
    return field;
  }
}
