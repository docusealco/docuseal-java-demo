package com.docuseal.esignature.document;

import com.fasterxml.jackson.annotation.JsonProperty;

public enum SigningStatus {
  @JsonProperty("draft")
  DRAFT,
  @JsonProperty("awaiting")
  AWAITING,
  @JsonProperty("opened")
  OPENED,
  @JsonProperty("started")
  STARTED,
  @JsonProperty("completed")
  COMPLETED,
  @JsonProperty("declined")
  DECLINED,
  @JsonProperty("expired")
  EXPIRED
}
