package com.docuseal.esignature.document;

/** How many documents of an account each tab of the list holds. */
public record DocumentCounts(long all, long registrations, long oneOff, long archived) {}
