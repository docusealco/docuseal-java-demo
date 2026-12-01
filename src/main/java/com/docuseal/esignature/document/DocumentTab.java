package com.docuseal.esignature.document;

/** The tabs of the documents list, as the {@code tab} query parameter names them. */
public enum DocumentTab {
  ALL("all"),
  REGISTRATIONS("registrations"),
  ONE_OFF("one-off"),
  ARCHIVED("archived");

  private final String parameter;

  DocumentTab(String parameter) {
    this.parameter = parameter;
  }

  String parameter() {
    return parameter;
  }
}
