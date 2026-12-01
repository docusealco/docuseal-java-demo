package com.docuseal.esignature.document;

import java.util.Arrays;
import org.springframework.core.convert.converter.Converter;
import org.springframework.stereotype.Component;

/** Binds the {@code tab} query parameter, which is spelled differently from the enum constants. */
@Component
class DocumentTabConverter implements Converter<String, DocumentTab> {

  @Override
  public DocumentTab convert(String source) {
    return Arrays.stream(DocumentTab.values())
        .filter(tab -> tab.parameter().equals(source))
        .findFirst()
        .orElseThrow(() -> new IllegalArgumentException("Unknown tab: " + source));
  }
}
