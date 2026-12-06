package com.trackberry;

import java.util.List;
import java.util.Objects;

/**
 * One customer (or supplier, or forwarder) of the ERP, to keep in Trackberry's companies with
 * {@link ErpSync#syncCompany(ErpCompany)}. The role defaults to {@link CompanyRole#CUSTOMER}.
 *
 * <p>{@code aliases} are other spellings of the name that documents use. They are only ever added,
 * never removed, so a spelling someone taught Trackberry by hand survives the sync.
 *
 * <pre>{@code
 * ErpCompany item = ErpCompany.builder()
 *     .erpCode("C-1001")
 *     .name("Acme Produce")
 *     .country("ES")
 *     .alias("Acme Produce S.L.")
 *     .build();
 * }</pre>
 */
public final class ErpCompany {
  private final String erpCode;
  private final String name;
  private final String country;
  private final List<String> aliases;
  private final CompanyRole role;

  private ErpCompany(Builder b) {
    this.erpCode = b.erpCode;
    this.name = b.name;
    this.country = b.country;
    this.aliases = List.copyOf(b.aliases);
    this.role = b.role;
  }

  public static Builder builder() {
    return new Builder();
  }

  /** The ERP's code for the company. */
  public String getErpCode() {
    return erpCode;
  }

  /** Required to create the company; null on an existing one leaves its name as is. */
  public String getName() {
    return name;
  }

  /** The ISO alpha-2 country code, or null to leave the stored country as is. */
  public String getCountry() {
    return country;
  }

  /** Other spellings of the name (never null, possibly empty). */
  public List<String> getAliases() {
    return aliases;
  }

  public CompanyRole getRole() {
    return role;
  }

  @Override
  public String toString() {
    return "ErpCompany[" + role.getValue() + " " + erpCode + "]";
  }

  /** Builds an {@link ErpCompany}. Nothing is checked until the item is synced. */
  public static final class Builder {
    private String erpCode;
    private String name;
    private String country;
    private final java.util.ArrayList<String> aliases = new java.util.ArrayList<>();
    private CompanyRole role = CompanyRole.CUSTOMER;

    private Builder() {}

    public Builder erpCode(String erpCode) {
      this.erpCode = erpCode;
      return this;
    }

    public Builder name(String name) {
      this.name = name;
      return this;
    }

    /** The ISO alpha-2 country code, such as {@code ES}. */
    public Builder country(String country) {
      this.country = country;
      return this;
    }

    /** Adds one other spelling of the name. */
    public Builder alias(String alias) {
      this.aliases.add(Objects.requireNonNull(alias, "alias"));
      return this;
    }

    /** Replaces the other spellings of the name. */
    public Builder aliases(List<String> aliases) {
      this.aliases.clear();
      for (String alias : aliases) alias(alias);
      return this;
    }

    /** {@link CompanyRole#CUSTOMER} by default. */
    public Builder role(CompanyRole role) {
      this.role = Objects.requireNonNull(role, "role");
      return this;
    }

    public ErpCompany build() {
      return new ErpCompany(this);
    }
  }
}
