package com.trackberry;

/** The role a company has for the organization, as {@code roles} on the API's companies. */
public enum CompanyRole {
  SUPPLIER("supplier"),
  FORWARDER("forwarder"),
  CUSTOMER("customer");

  private final String value;

  CompanyRole(String value) {
    this.value = value;
  }

  /** The value the API uses ({@code supplier}, {@code forwarder}, {@code customer}). */
  public String getValue() {
    return value;
  }
}
