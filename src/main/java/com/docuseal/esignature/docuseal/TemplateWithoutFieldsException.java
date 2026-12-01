package com.docuseal.esignature.docuseal;

/** DocuSeal refused to create a submission because the template has no fields yet. */
public class TemplateWithoutFieldsException extends DocusealException {

  public TemplateWithoutFieldsException(DocusealException cause) {
    super(cause.getMessage(), cause);
  }
}
