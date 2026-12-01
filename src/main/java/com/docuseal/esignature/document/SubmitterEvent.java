package com.docuseal.esignature.document;

/** What a signer did, as reported by a DocuSeal webhook. */
public enum SubmitterEvent {
  OPENED,
  STARTED,
  DECLINED,
  COMPLETED
}
