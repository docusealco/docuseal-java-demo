package com.docuseal.esignature.docuseal;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class DocusealPropertiesTest {

  @Test
  void derivesTheCloudUrls() {
    DocusealProperties properties = properties("docuseal.eu");

    assertThat(properties.apiUrl()).isEqualTo("https://api.docuseal.eu");
    assertThat(properties.embedHost()).isEqualTo("cdn.docuseal.eu");
    assertThat(properties.formUrl()).isEqualTo("https://docuseal.eu/s");
    assertThat(properties.templateFormUrl()).isEqualTo("https://docuseal.eu/d");
  }

  @Test
  void derivesTheOnPremisesUrls() {
    DocusealProperties properties = properties("docuseal.example.com");

    assertThat(properties.apiUrl()).isEqualTo("https://docuseal.example.com/api");
    assertThat(properties.embedHost()).isEqualTo("docuseal.example.com");
  }

  @Test
  void isConfiguredOnlyWithTheKeyAndTheUserEmail() {
    assertThat(properties("docuseal.com").isConfigured()).isTrue();
    assertThat(
            new DocusealProperties("", "user@example.com", "docuseal.com", "", "").isConfigured())
        .isFalse();
    assertThat(new DocusealProperties("key", " ", "docuseal.com", "", "").isConfigured()).isFalse();
  }

  private static DocusealProperties properties(String host) {
    return new DocusealProperties("key", "user@example.com", host, "", "");
  }
}
