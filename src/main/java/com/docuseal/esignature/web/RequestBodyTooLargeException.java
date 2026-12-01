package com.docuseal.esignature.web;

import java.io.IOException;

/** Thrown while reading a request body that turns out to be over the limit. */
class RequestBodyTooLargeException extends IOException {

  RequestBodyTooLargeException() {
    super("The request body is too large");
  }
}
