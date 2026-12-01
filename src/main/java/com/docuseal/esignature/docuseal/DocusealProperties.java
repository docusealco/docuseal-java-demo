package com.docuseal.esignature.docuseal;

import jakarta.validation.constraints.Pattern;
import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.StringUtils;
import org.springframework.validation.annotation.Validated;

/**
 * DocuSeal settings, bound from the {@code DOCUSEAL_*} environment variables in {@code
 * application.properties}.
 *
 * @param apiKey API key, also used to sign the embed tokens
 * @param userEmail email of the DocuSeal user that owns the key
 * @param host {@code docuseal.com}, {@code docuseal.eu} or an on-premises domain
 * @param webhookSecret expected value of the {@code X-Webhook-Secret} header, optional
 * @param webhookHmacSecret signing secret for the {@code X-Docuseal-Signature} header, optional
 */
@ConfigurationProperties("docuseal")
@Validated
public record DocusealProperties(
    @DefaultValue("") String apiKey,
    @DefaultValue("") String userEmail,
    @DefaultValue("docuseal.com")
        @Pattern(
            regexp = "[A-Za-z0-9.-]+(:\\d+)?",
            message = "must be a domain such as docuseal.com, without a scheme or a path")
        String host,
    @DefaultValue("") String webhookSecret,
    @DefaultValue("") String webhookHmacSecret) {

  private static final Set<String> CLOUD_HOSTS = Set.of("docuseal.com", "docuseal.eu");

  public boolean isConfigured() {
    return StringUtils.hasText(apiKey) && StringUtils.hasText(userEmail);
  }

  public boolean isCloud() {
    return CLOUD_HOSTS.contains(host);
  }

  public String apiUrl() {
    return isCloud() ? "https://api." + host : "https://" + host + "/api";
  }

  public String embedHost() {
    return isCloud() ? "cdn." + host : host;
  }

  public String formUrl() {
    return "https://" + host + "/s";
  }

  public String templateFormUrl() {
    return "https://" + host + "/d";
  }
}
