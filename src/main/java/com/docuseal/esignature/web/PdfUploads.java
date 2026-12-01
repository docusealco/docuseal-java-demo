package com.docuseal.esignature.web;

import com.docuseal.esignature.docuseal.DocusealClient.PdfFile;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

/**
 * The multipart form of every upload: one to ten PDF files and, where the form has it, a name. The
 * size limits are in {@code spring.servlet.multipart.*}.
 *
 * @param name the name to give the template, or null to use the name of the first file
 */
public record PdfUploads(
    @NotEmpty(message = "Please upload at least one PDF.")
        @Size(max = 10, message = "You can upload up to 10 files at once.")
        List<@Pdf MultipartFile> files,
    @Size(max = 255, message = "The name can be up to 255 characters long.") String name) {

  /** A file input that was left empty still sends a part, without a file name. */
  public PdfUploads {
    files =
        files == null
            ? List.of()
            : files.stream()
                .filter(file -> StringUtils.hasText(file.getOriginalFilename()))
                .toList();
    name = StringUtils.hasText(name) ? name.strip() : null;
  }

  public List<PdfFile> pdfFiles() {
    return files.stream()
        .map(file -> new PdfFile(StringUtils.getFilename(file.getOriginalFilename()), file))
        .toList();
  }
}
