package com.docuseal.esignature.web;

import com.docuseal.esignature.docuseal.DocusealClient.RemoteFile;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

public final class Downloads {

  private Downloads() {}

  /**
   * Passes a file from DocuSeal on to the browser as it arrives. The body is a stream and not a
   * {@code Resource}, for which Spring MVC would offer byte ranges that a remote stream cannot
   * serve.
   */
  public static ResponseEntity<StreamingResponseBody> attachment(RemoteFile file) {
    ContentDisposition disposition =
        ContentDisposition.attachment().filename(file.filename(), StandardCharsets.UTF_8).build();

    return ResponseEntity.ok()
        .contentType(file.mediaType())
        .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
        .body(out -> {
          try (InputStream content = file.content()) {
            content.transferTo(out);
          }
        });
  }
}
