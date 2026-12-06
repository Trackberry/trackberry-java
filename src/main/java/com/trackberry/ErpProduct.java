package com.trackberry;

/**
 * One article of the ERP's item master, to keep in Trackberry's product catalogue with {@link
 * ErpSync#syncProduct(ErpProduct)}.
 *
 * <p>The ERP numbers are strings, as the API keeps them. Send {@code produce} as the lower-case
 * English name (for example {@code pear}) and {@code originCountry} as the ISO alpha-2 code
 * ({@code PE}, not {@code Peru}): the API stores those forms, and a different spelling makes every
 * run report an update.
 *
 * <p>When both ERP numbers are set, the five attributes ({@code produce}, {@code variety}, {@code
 * calibre}, {@code packFormat}, {@code originCountry}) and {@code organic} are authoritative: null
 * means "any value" and clears what Trackberry holds. Without ERP numbers, null means "leave as
 * is".
 *
 * <pre>{@code
 * ErpProduct item = ErpProduct.builder()
 *     .sku("PEAR-11049-21")
 *     .description("Pears, class I")
 *     .erpArticleNumber("11049")
 *     .erpSubArticleNumber("21")
 *     .produce("pear")
 *     .originCountry("PE")
 *     .build();
 * }</pre>
 */
public final class ErpProduct {
  private final String sku;
  private final String description;
  private final String unit;
  private final String erpArticleNumber;
  private final String erpSubArticleNumber;
  private final String produce;
  private final String variety;
  private final String calibre;
  private final String packFormat;
  private final String originCountry;
  private final Boolean organic;
  private final boolean discontinued;

  private ErpProduct(Builder b) {
    this.sku = b.sku;
    this.description = b.description;
    this.unit = b.unit;
    this.erpArticleNumber = b.erpArticleNumber;
    this.erpSubArticleNumber = b.erpSubArticleNumber;
    this.produce = b.produce;
    this.variety = b.variety;
    this.calibre = b.calibre;
    this.packFormat = b.packFormat;
    this.originCountry = b.originCountry;
    this.organic = b.organic;
    this.discontinued = b.discontinued;
  }

  public static Builder builder() {
    return new Builder();
  }

  /** The organization's own item code. */
  public String getSku() {
    return sku;
  }

  public String getDescription() {
    return description;
  }

  public String getUnit() {
    return unit;
  }

  public String getErpArticleNumber() {
    return erpArticleNumber;
  }

  public String getErpSubArticleNumber() {
    return erpSubArticleNumber;
  }

  public String getProduce() {
    return produce;
  }

  public String getVariety() {
    return variety;
  }

  public String getCalibre() {
    return calibre;
  }

  public String getPackFormat() {
    return packFormat;
  }

  public String getOriginCountry() {
    return originCountry;
  }

  /** Null when the product covers organic and conventional alike. */
  public Boolean getOrganic() {
    return organic;
  }

  /** Whether the ERP no longer carries the article. */
  public boolean isDiscontinued() {
    return discontinued;
  }

  @Override
  public String toString() {
    return "ErpProduct[sku=" + sku + ", erp=" + erpArticleNumber + "/" + erpSubArticleNumber + "]";
  }

  /** Builds an {@link ErpProduct}. Nothing is checked until the item is synced. */
  public static final class Builder {
    private String sku;
    private String description;
    private String unit;
    private String erpArticleNumber;
    private String erpSubArticleNumber;
    private String produce;
    private String variety;
    private String calibre;
    private String packFormat;
    private String originCountry;
    private Boolean organic;
    private boolean discontinued;

    private Builder() {}

    public Builder sku(String sku) {
      this.sku = sku;
      return this;
    }

    /** Null leaves the stored description as is. */
    public Builder description(String description) {
      this.description = description;
      return this;
    }

    /** Null leaves the stored unit as is. */
    public Builder unit(String unit) {
      this.unit = unit;
      return this;
    }

    public Builder erpArticleNumber(String erpArticleNumber) {
      this.erpArticleNumber = erpArticleNumber;
      return this;
    }

    public Builder erpSubArticleNumber(String erpSubArticleNumber) {
      this.erpSubArticleNumber = erpSubArticleNumber;
      return this;
    }

    /** The lower-case English produce name, such as {@code pear}. */
    public Builder produce(String produce) {
      this.produce = produce;
      return this;
    }

    public Builder variety(String variety) {
      this.variety = variety;
      return this;
    }

    public Builder calibre(String calibre) {
      this.calibre = calibre;
      return this;
    }

    public Builder packFormat(String packFormat) {
      this.packFormat = packFormat;
      return this;
    }

    /** The ISO alpha-2 country code, such as {@code PE}. */
    public Builder originCountry(String originCountry) {
      this.originCountry = originCountry;
      return this;
    }

    public Builder organic(Boolean organic) {
      this.organic = organic;
      return this;
    }

    /** False by default. */
    public Builder discontinued(boolean discontinued) {
      this.discontinued = discontinued;
      return this;
    }

    public ErpProduct build() {
      return new ErpProduct(this);
    }
  }
}
