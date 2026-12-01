package com.docuseal.esignature.event;

import com.fasterxml.jackson.annotation.JsonProperty;

public enum EventKind {
  @JsonProperty("meeting")
  MEETING,
  @JsonProperty("conference")
  CONFERENCE,
  @JsonProperty("sport")
  SPORT
}
