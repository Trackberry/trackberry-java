package com.trackberry;

import com.trackberry.client.ApiException;
import com.trackberry.client.api.CompaniesApi;
import com.trackberry.client.api.ProductsAndOrdersApi;
import com.trackberry.client.model.AddCompanyAliasRequest;
import com.trackberry.client.model.Company;
import com.trackberry.client.model.CompanyList;
import com.trackberry.client.model.CreateCompanyRequest;
import com.trackberry.client.model.CreateProductRequest;
import com.trackberry.client.model.CreateProductRequestErpArticleNumber;
import com.trackberry.client.model.CreateProductRequestErpSubArticleNumber;
import com.trackberry.client.model.Product;
import com.trackberry.client.model.ProductList;
import com.trackberry.client.model.UpdateCompanyRequest;
import com.trackberry.client.model.UpdateProductRequest;
import com.trackberry.client.model.UpdateProductRequestErpArticleNumber;
import com.trackberry.client.model.UpdateProductRequestErpSubArticleNumber;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CancellationException;

/**
 * Keeps an ERP's articles and customers in Trackberry: one call looks the record up, creates it
 * when it is missing, patches only the fields that differ, and does nothing when it already
 * matches, so it is safe to run on every export. Reach it with {@link Trackberry#erpSync()}.
 *
 * <pre>{@code
 * SyncResult<ErpProduct, Product> result = trackberry.erpSync().syncProduct(
 *     ErpProduct.builder().sku("PEAR-11049-21").erpArticleNumber("11049").erpSubArticleNumber("21")
 *         .produce("pear").originCountry("PE").build());
 * if (result.isFailed()) System.err.println(result.getError().getMessage());
 * }</pre>
 *
 * <p>Every request goes through the client's HTTP layer, so it has the retries, the automatic
 * {@code Idempotency-Key} on writes, the pinned {@code Trackberry-Version} and the typed errors.
 *
 * <p>A single-item call returns a {@link SyncResult} and does not throw for an API error, a local
 * validation error ({@link SyncValidationException}) or an {@link AmbiguousLookupException}: the
 * result is {@link SyncOutcome#FAILED} and carries the error (and, for a company, the entity when
 * it was written before the failure). Call {@link SyncResult#throwIfFailed()} to get an exception
 * instead. The batch calls run the items one after the other, return one result per input in
 * order, and carry on after a failed item. Neither swallows a thread interrupt (it raises {@link
 * CancellationException}) nor a programming error such as a null item.
 */
public final class ErpSync {
  private static final int LOOKUP_LIMIT = 2;

  private final ProductsAndOrdersApi products;
  private final CompaniesApi companies;

  ErpSync(ProductsAndOrdersApi products, CompaniesApi companies) {
    this.products = products;
    this.companies = companies;
  }

  // ---------------------------------------------------------------- products

  /**
   * Makes the product for one ERP article exist and match.
   *
   * <p>It is looked up by both ERP numbers when the item has them, otherwise by SKU (discontinued
   * products are found too). More than one match is an {@link AmbiguousLookupException}. A missing
   * product is created ({@link SyncOutcome#CREATED}), unless the item is discontinued, which
   * creates nothing ({@link SyncOutcome#UNCHANGED}, entity null). An existing one gets a patch of
   * only the fields that differ ({@link SyncOutcome#UPDATED}) or no request at all ({@link
   * SyncOutcome#UNCHANGED}). If the create fails with {@code product_exists} (a retried create
   * whose first attempt landed), the product is looked up once more and synced as an existing one.
   */
  public SyncResult<ErpProduct, Product> syncProduct(ErpProduct item) {
    Objects.requireNonNull(item, "item");
    try {
      return doSyncProduct(item);
    } catch (TrackberryException e) {
      return SyncResult.failed(item, null, e);
    }
  }

  /** {@link #syncProduct(ErpProduct)} for each item in order; a failed item does not stop the rest. */
  public List<SyncResult<ErpProduct, Product>> syncProducts(List<ErpProduct> items) {
    List<SyncResult<ErpProduct, Product>> results = new ArrayList<>(items.size());
    for (ErpProduct item : items) results.add(syncProduct(item));
    return results;
  }

  private SyncResult<ErpProduct, Product> doSyncProduct(ErpProduct item) {
    boolean pair = hasErpNumbers(item);
    boolean oneNumber = !isBlank(item.getErpArticleNumber()) != !isBlank(item.getErpSubArticleNumber());
    if (oneNumber) {
      throw new SyncValidationException(
          "A product needs both erp_article_number and erp_sub_article_number, or neither");
    }
    if (!pair && isBlank(item.getSku())) {
      throw new SyncValidationException("A product needs both ERP numbers or a sku to be found");
    }

    Product found = findProduct(item);
    if (found == null) {
      if (item.isDiscontinued()) return SyncResult.unchanged(item, null);
      if (isBlank(item.getSku())) {
        throw new SyncValidationException("A product that does not exist yet needs a sku to be created");
      }
      try {
        return SyncResult.created(item, createProduct(buildCreate(item, pair)));
      } catch (TrackberryException e) {
        if (!"product_exists".equals(e.getCode())) throw e;
        try {
          found = findProduct(item);
        } catch (AmbiguousLookupException ambiguous) {
          found = null;
        }
        if (found == null) throw e;
      }
    }
    return patchProduct(item, found, pair);
  }

  private Product findProduct(ErpProduct item) {
    ProductsAndOrdersApi.APIListProductsRequest.Builder request =
        ProductsAndOrdersApi.APIListProductsRequest.newBuilder().limit(LOOKUP_LIMIT);
    String key;
    if (hasErpNumbers(item)) {
      request.erpArticleNumber(item.getErpArticleNumber()).erpSubArticleNumber(item.getErpSubArticleNumber());
      key = "ERP article " + item.getErpArticleNumber() + "/" + item.getErpSubArticleNumber();
    } else {
      request.sku(item.getSku());
      key = "sku " + item.getSku();
    }
    ProductList page;
    try {
      page = products.listProducts(request.build());
    } catch (ApiException e) {
      throw convert(e);
    }
    List<Product> data = page.getData() == null ? List.of() : page.getData();
    if (data.size() > 1 || Boolean.TRUE.equals(page.getHasMore())) {
      List<String> ids = new ArrayList<>();
      for (Product p : data) ids.add(p.getId());
      throw new AmbiguousLookupException("product", key, ids);
    }
    return data.isEmpty() ? null : data.get(0);
  }

  private static CreateProductRequest buildCreate(ErpProduct item, boolean pair) {
    CreateProductRequest request = new CreateProductRequest().sku(item.getSku());
    if (item.getDescription() != null) request.description(item.getDescription());
    if (item.getUnit() != null) request.unit(item.getUnit());
    if (pair) {
      // The API wants all five attributes with the numbers; null means "any value".
      request
          .erpArticleNumber(new CreateProductRequestErpArticleNumber(item.getErpArticleNumber()))
          .erpSubArticleNumber(new CreateProductRequestErpSubArticleNumber(item.getErpSubArticleNumber()))
          .produce(item.getProduce())
          .variety(item.getVariety())
          .calibre(item.getCalibre())
          .packFormat(item.getPackFormat())
          .originCountry(item.getOriginCountry())
          .organic(item.getOrganic());
    } else {
      if (item.getProduce() != null) request.produce(item.getProduce());
      if (item.getVariety() != null) request.variety(item.getVariety());
      if (item.getCalibre() != null) request.calibre(item.getCalibre());
      if (item.getPackFormat() != null) request.packFormat(item.getPackFormat());
      if (item.getOriginCountry() != null) request.originCountry(item.getOriginCountry());
      if (item.getOrganic() != null) request.organic(item.getOrganic());
    }
    return request;
  }

  private SyncResult<ErpProduct, Product> patchProduct(ErpProduct item, Product found, boolean pair) {
    UpdateProductRequest patch = new UpdateProductRequest();
    boolean changed = false;

    if (item.getSku() != null && !item.getSku().equals(found.getSku())) {
      patch.sku(item.getSku());
      changed = true;
    }
    if (item.getDescription() != null && !item.getDescription().equals(found.getDescription())) {
      patch.description(item.getDescription());
      changed = true;
    }
    if (item.getUnit() != null && !item.getUnit().equals(found.getUnit())) {
      patch.unit(item.getUnit());
      changed = true;
    }

    // Giving ERP numbers to a product that had none needs all five attributes in the same request.
    boolean sendNumbers = false;
    boolean sendAttributes = false;
    if (pair) {
      sendNumbers =
          !equalsIgnoreCase(item.getErpArticleNumber(), found.getErpArticleNumber())
              || !equalsIgnoreCase(item.getErpSubArticleNumber(), found.getErpSubArticleNumber());
      sendAttributes = sendNumbers && isBlank(found.getErpArticleNumber()) && isBlank(found.getErpSubArticleNumber());
    }
    if (sendNumbers) {
      patch.erpArticleNumber(new UpdateProductRequestErpArticleNumber(item.getErpArticleNumber()));
      patch.erpSubArticleNumber(new UpdateProductRequestErpSubArticleNumber(item.getErpSubArticleNumber()));
      changed = true;
    }

    // With ERP numbers the attributes are authoritative (null clears); without, null leaves as is.
    if (differs(pair, item.getProduce(), found.getProduce(), true)) {
      patch.produce(item.getProduce());
      changed = true;
    } else if (sendAttributes) {
      patch.produce(item.getProduce());
    }
    if (differs(pair, item.getVariety(), found.getVariety(), false)) {
      patch.variety(item.getVariety());
      changed = true;
    } else if (sendAttributes) {
      patch.variety(item.getVariety());
    }
    if (differs(pair, item.getCalibre(), found.getCalibre(), false)) {
      patch.calibre(item.getCalibre());
      changed = true;
    } else if (sendAttributes) {
      patch.calibre(item.getCalibre());
    }
    if (differs(pair, item.getPackFormat(), found.getPackFormat(), false)) {
      patch.packFormat(item.getPackFormat());
      changed = true;
    } else if (sendAttributes) {
      patch.packFormat(item.getPackFormat());
    }
    if (differs(pair, item.getOriginCountry(), found.getOriginCountry(), true)) {
      patch.originCountry(item.getOriginCountry());
      changed = true;
    } else if (sendAttributes) {
      patch.originCountry(item.getOriginCountry());
    }
    if ((pair || item.getOrganic() != null) && !Objects.equals(item.getOrganic(), found.getOrganic())) {
      patch.organic(item.getOrganic());
      changed = true;
    } else if (sendAttributes) {
      patch.organic(item.getOrganic());
    }

    if (item.isDiscontinued() && found.getDiscontinuedAt() == null) {
      patch.discontinued(true);
      changed = true;
    } else if (!item.isDiscontinued() && found.getDiscontinuedAt() != null) {
      patch.discontinued(false);
      changed = true;
    }

    if (!changed) return SyncResult.unchanged(item, found);
    return SyncResult.updated(item, updateProduct(found.getId(), patch));
  }

  /** Whether an attribute must be patched: authoritative with ERP numbers, otherwise only when given. */
  private static boolean differs(boolean authoritative, String wanted, String stored, boolean ignoreCase) {
    if (!authoritative && wanted == null) return false;
    return ignoreCase ? !equalsIgnoreCase(wanted, stored) : !Objects.equals(wanted, stored);
  }

  private Product createProduct(CreateProductRequest body) {
    try {
      return products.createProduct(
          ProductsAndOrdersApi.APICreateProductRequest.newBuilder().createProductRequest(body).build());
    } catch (ApiException e) {
      throw convert(e);
    }
  }

  private Product updateProduct(String id, UpdateProductRequest body) {
    try {
      return products.updateProduct(
          ProductsAndOrdersApi.APIUpdateProductRequest.newBuilder().id(id).updateProductRequest(body).build());
    } catch (ApiException e) {
      throw convert(e);
    }
  }

  // --------------------------------------------------------------- companies

  /**
   * Makes the company for one ERP customer (or supplier, or forwarder) exist and match.
   *
   * <p>It is looked up by role and ERP code; more than one match is an {@link
   * AmbiguousLookupException}, since ERP codes are not guaranteed unique. A missing company is
   * created with that role and code ({@link SyncOutcome#CREATED}); if the create fails with {@code
   * company_exists} the company is looked up once more and synced as an existing one. An existing
   * one gets a patch of the name and country when they differ, and of the code when only its case
   * differs; {@code roles} is never sent, since it replaces the whole list. Other spellings are
   * added when the company does not know them yet and never removed; adding one makes the outcome
   * {@link SyncOutcome#UPDATED} (or {@link SyncOutcome#CREATED}). If adding a spelling fails after
   * the company was written, the result is {@link SyncOutcome#FAILED} but still carries the company.
   */
  public SyncResult<ErpCompany, Company> syncCompany(ErpCompany item) {
    Objects.requireNonNull(item, "item");
    Company[] reached = new Company[1];
    try {
      return doSyncCompany(item, reached);
    } catch (TrackberryException e) {
      return SyncResult.failed(item, reached[0], e);
    }
  }

  /** {@link #syncCompany(ErpCompany)} for each item in order; a failed item does not stop the rest. */
  public List<SyncResult<ErpCompany, Company>> syncCompanies(List<ErpCompany> items) {
    List<SyncResult<ErpCompany, Company>> results = new ArrayList<>(items.size());
    for (ErpCompany item : items) results.add(syncCompany(item));
    return results;
  }

  private SyncResult<ErpCompany, Company> doSyncCompany(ErpCompany item, Company[] reached) {
    if (isBlank(item.getErpCode())) {
      throw new SyncValidationException("A company needs an erp_code");
    }

    Company current = findCompany(item);
    boolean created = false;
    boolean changed = false;
    if (current == null) {
      if (isBlank(item.getName())) {
        throw new SyncValidationException("A company that does not exist yet needs a name to be created");
      }
      try {
        current = createCompany(buildCreate(item));
        created = true;
        reached[0] = current;
      } catch (TrackberryException e) {
        if (!"company_exists".equals(e.getCode())) throw e;
        try {
          current = findCompany(item);
        } catch (AmbiguousLookupException ambiguous) {
          current = null;
        }
        if (current == null) throw e;
      }
    }
    reached[0] = current;

    if (!created) {
      // The generated model starts roles as an empty list, which would be sent as "roles": [] and
      // wipe the company's roles (PATCH replaces the whole list). Null leaves it out of the body.
      UpdateCompanyRequest patch = new UpdateCompanyRequest().roles(null);
      boolean patched = false;
      if (item.getName() != null && !item.getName().equals(current.getName())) {
        patch.name(item.getName());
        patched = true;
      }
      if (item.getCountry() != null && !item.getCountry().equalsIgnoreCase(current.getCountry())) {
        patch.country(item.getCountry());
        patched = true;
      }
      // Only the default code is renamed by erp_code, so touch it only when it is this very code.
      String stored = current.getErpCode();
      if (stored != null && stored.equalsIgnoreCase(item.getErpCode()) && !stored.equals(item.getErpCode())) {
        patch.erpCode(item.getErpCode());
        patched = true;
      }
      if (patched) {
        current = updateCompany(current.getId(), patch);
        reached[0] = current;
        changed = true;
      }
    }

    Set<String> known = new HashSet<>();
    known.add(normalize(current.getName()));
    if (current.getAliases() != null) {
      for (String alias : current.getAliases()) known.add(normalize(alias));
    }
    for (String alias : item.getAliases()) {
      String key = normalize(alias);
      if (key.isEmpty() || !known.add(key)) continue;
      Company answer = addAlias(current.getId(), alias);
      if (answer != null) current = answer;
      reached[0] = current;
      changed = true;
    }

    if (created) return SyncResult.created(item, current);
    return changed ? SyncResult.updated(item, current) : SyncResult.unchanged(item, current);
  }

  private Company findCompany(ErpCompany item) {
    CompanyList page;
    try {
      page =
          companies.listCompanies(
              CompaniesApi.APIListCompaniesRequest.newBuilder()
                  .role(item.getRole().getValue())
                  .erpCode(item.getErpCode())
                  .limit(LOOKUP_LIMIT)
                  .build());
    } catch (ApiException e) {
      throw convert(e);
    }
    List<Company> data = page.getData() == null ? List.of() : page.getData();
    if (data.size() > 1 || Boolean.TRUE.equals(page.getHasMore())) {
      List<String> ids = new ArrayList<>();
      for (Company c : data) ids.add(c.getId());
      throw new AmbiguousLookupException(
          item.getRole().getValue(), "erp_code " + item.getErpCode(), ids);
    }
    return data.isEmpty() ? null : data.get(0);
  }

  private static CreateCompanyRequest buildCreate(ErpCompany item) {
    CreateCompanyRequest request =
        new CreateCompanyRequest()
            .name(item.getName())
            .roles(List.of(CreateCompanyRequest.RolesEnum.fromValue(item.getRole().getValue())))
            .erpCode(item.getErpCode());
    if (item.getCountry() != null) request.country(item.getCountry());
    return request;
  }

  private Company createCompany(CreateCompanyRequest body) {
    try {
      return companies.createCompany(
          CompaniesApi.APICreateCompanyRequest.newBuilder().createCompanyRequest(body).build());
    } catch (ApiException e) {
      throw convert(e);
    }
  }

  private Company updateCompany(String id, UpdateCompanyRequest body) {
    try {
      return companies.updateCompany(
          CompaniesApi.APIUpdateCompanyRequest.newBuilder().id(id).updateCompanyRequest(body).build());
    } catch (ApiException e) {
      throw convert(e);
    }
  }

  private Company addAlias(String id, String alias) {
    try {
      return companies.addCompanyAlias(
          CompaniesApi.APIAddCompanyAliasRequest.newBuilder()
              .id(id)
              .addCompanyAliasRequest(new AddCompanyAliasRequest().name(alias))
              .build());
    } catch (ApiException e) {
      throw convert(e);
    }
  }

  // ----------------------------------------------------------------- helpers

  /**
   * The generated methods wrap I/O failures and thread interrupts in the checked {@code
   * ApiException}. An interrupt is not an API error: the flag is restored and the sync stops.
   */
  private static RuntimeException convert(ApiException e) {
    if (e.getCause() instanceof InterruptedException) {
      Thread.currentThread().interrupt();
      CancellationException cancelled = new CancellationException("Interrupted while syncing with Trackberry");
      cancelled.initCause(e.getCause());
      return cancelled;
    }
    return TrackberryException.fromApiException(e);
  }

  private static boolean hasErpNumbers(ErpProduct item) {
    return !isBlank(item.getErpArticleNumber()) && !isBlank(item.getErpSubArticleNumber());
  }

  private static boolean isBlank(String value) {
    return value == null || value.isBlank();
  }

  private static boolean equalsIgnoreCase(String a, String b) {
    return a == null ? b == null : a.equalsIgnoreCase(b);
  }

  /** Lower-cased, with everything but letters and digits removed: how spellings are compared. */
  static String normalize(String name) {
    return name == null ? "" : name.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]", "");
  }
}
