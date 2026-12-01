package com.docuseal.esignature.web;

/** DocuSeal failed and the user gets a message that fits the page they are on. */
public class BadGatewayException extends RuntimeException {

  public BadGatewayException(String message) {
    super(message);
  }
}
