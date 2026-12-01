package com.docuseal.esignature.web;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/**
 * Every list of the API is paginated 10 per page, in an order the list itself decides. The
 * controllers take only the page number, so a client cannot change the size or the order as it
 * could with a {@code Pageable} argument.
 */
public final class Pages {

  private static final int SIZE = 10;

  private Pages() {}

  /**
   * @param page the page number from 1
   */
  public static Pageable of(int page, Sort sort) {
    return PageRequest.of(page - 1, SIZE, sort);
  }
}
