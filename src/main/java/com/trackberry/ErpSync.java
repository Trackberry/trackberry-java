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
import java.text.Normalizer;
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
 * <p>Every input string is trimmed and its runs of whitespace collapsed to one space (as the server does)
 * before it is compared or sent, and a whitespace-only value counts as absent. Send the forms the API stores, or every run reports an update: {@code produce} as the
 * lower-case English name, countries as ISO alpha-2 codes ({@code GB}, not {@code UK}, which is
 * stored as {@code GB}), and {@code packFormat} as written in Trackberry (the server compares it by
 * weight, so "6000 g" equals "6 kg"). Aliases are compared ignoring case, spaces and punctuation,
 * and the server folds legal-form spellings, so "S.L." and "Sociedad Limitada" are one spelling.
 *
 * <p>A single-item call returns a {@link SyncResult} and does not throw for an API error, a local
 * validation error ({@link SyncValidationException}), an {@link AmbiguousLookupException}, an
 * authentication or permission error or a connection failure: the result is {@link
 * SyncOutcome#FAILED} and carries the error and, when the record had been found or written before
 * the failure, that record. Call {@link SyncResult#throwIfFailed()} to get an exception instead.
 * A thread interrupt (a {@link CancellationException}) and a programming error such as a null item
 * still throw from the single-item calls too.
 *
 * <p>The batch calls run the items one after the other and return one result per input, in order.
 * A failure about the item itself is recorded in its result and the batch carries on: a 400, 404,
 * 409, 422 or other 4xx answer except 401, 403 and 429, a validation error, an ambiguous lookup.
 * Anything that would fail every item aborts the batch by throwing: authentication (401) and
 * permission (403) errors, a rate limit (429) left after the client's retries, a connection
 * failure or timeout left after the retries, a 5xx, an answer that cannot be read, a thread
 * interrupt (a {@link CancellationException}) and a programming error such as a null item. The
 * helpers are idempotent, so running the batch again is safe.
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
   * <p>It is looked up by both ERP numbers when the item has them; if that finds nothing and the
   * item has a SKU, by SKU. Without ERP numbers it is looked up by SKU. Discontinued products are
   * found too. More than one match is an {@link AmbiguousLookupException}. A missing product is
   * created ({@link SyncOutcome#CREATED}), unless the item is discontinued, which creates nothing
   * ({@link SyncOutcome#UNCHANGED}, entity null). An existing one gets a patch of only the fields
   * that differ ({@link SyncOutcome#UPDATED}) or no request at all ({@link SyncOutcome#UNCHANGED}).
   * Giving ERP numbers to a product that lacks them (found by SKU) sends all five attributes and
   * {@code organic} too, as the API requires.
   *
   * <p>The SKU is looked up before the create, so {@code product_exists} here means a product with
   * that SKU appeared between the lookup and the create. The product is then looked up by SKU once
   * more and synced as an existing one.
   */
  public SyncResult<ErpProduct, Product> syncProduct(ErpProduct item) {
    return runProduct(item, false);
  }

  /**
   * {@link #syncProduct(ErpProduct)} for each item in order. A failure about one item is recorded in
   * its result; see the class documentation for the failures that abort the batch instead.
   */
  public List<SyncResult<ErpProduct, Product>> syncProducts(List<ErpProduct> items) {
    List<SyncResult<ErpProduct, Product>> results = new ArrayList<>(items.size());
    for (ErpProduct item : items) results.add(runProduct(item, true));
    return results;
  }

  private SyncResult<ErpProduct, Product> runProduct(ErpProduct original, boolean batch) {
    Objects.requireNonNull(original, "item");
    Product[] reached = new Product[1];
    try {
      return doSyncProduct(trimmed(original), reached).withItem(original);
    } catch (TrackberryException e) {
      if (batch && !recordable(e)) throw e;
      return SyncResult.failed(original, reached[0], e);
    }
  }

  private SyncResult<ErpProduct, Product> doSyncProduct(ErpProduct item, Product[] reached) {
    boolean pair = hasErpNumbers(item);
    boolean oneNumber = (item.getErpArticleNumber() != null) != (item.getErpSubArticleNumber() != null);
    if (oneNumber) {
      throw new SyncValidationException(
          "A product needs both erp_article_number and erp_sub_article_number, or neither");
    }
    if (!pair && item.getSku() == null) {
      throw new SyncValidationException("A product needs both ERP numbers or a sku to be found");
    }

    Product found = pair ? findProductByErpNumbers(item) : findProductBySku(item.getSku());
    if (found == null && pair && item.getSku() != null) found = findProductBySku(item.getSku());
    if (found == null) {
      if (item.isDiscontinued()) return SyncResult.unchanged(item, null);
      if (item.getSku() == null) {
        throw new SyncValidationException("A product that does not exist yet needs a sku to be created");
      }
      try {
        return SyncResult.created(item, createProduct(buildCreate(item, pair)));
      } catch (TrackberryException e) {
        if (!"product_exists".equals(e.getCode())) throw e;
        try {
          found = findProductBySku(item.getSku());
        } catch (AmbiguousLookupException ambiguous) {
          found = null;
        }
        if (found == null) throw e;
      }
    }
    reached[0] = found;
    return patchProduct(item, found, pair);
  }

  private Product findProductByErpNumbers(ErpProduct item) {
    return findProduct(
        ProductsAndOrdersApi.APIListProductsRequest.newBuilder()
            .erpArticleNumber(item.getErpArticleNumber())
            .erpSubArticleNumber(item.getErpSubArticleNumber()),
        "ERP article " + item.getErpArticleNumber() + "/" + item.getErpSubArticleNumber());
  }

  private Product findProductBySku(String sku) {
    return findProduct(ProductsAndOrdersApi.APIListProductsRequest.newBuilder().sku(sku), "sku " + sku);
  }

  private Product findProduct(ProductsAndOrdersApi.APIListProductsRequest.Builder request, String key) {
    ProductList page;
    try {
      page = products.listProducts(request.limit(LOOKUP_LIMIT).build());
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

    // Giving ERP numbers to a product that has none, or other ones, needs all five attributes and
    // organic in the same request, or the API answers erp_attributes_incomplete.
    boolean sendNumbers =
        pair
            && (!equalsIgnoreCase(item.getErpArticleNumber(), found.getErpArticleNumber())
                || !equalsIgnoreCase(item.getErpSubArticleNumber(), found.getErpSubArticleNumber()));
    if (sendNumbers) {
      patch.erpArticleNumber(new UpdateProductRequestErpArticleNumber(item.getErpArticleNumber()));
      patch.erpSubArticleNumber(new UpdateProductRequestErpSubArticleNumber(item.getErpSubArticleNumber()));
      patch.produce(item.getProduce());
      patch.variety(item.getVariety());
      patch.calibre(item.getCalibre());
      patch.packFormat(item.getPackFormat());
      patch.originCountry(item.getOriginCountry());
      patch.organic(item.getOrganic());
      changed = true;
    } else {
      // With ERP numbers the attributes are authoritative (null clears); without, null leaves as is.
      if (differs(pair, item.getProduce(), found.getProduce(), true)) {
        patch.produce(item.getProduce());
        changed = true;
      }
      if (differs(pair, item.getVariety(), found.getVariety(), false)) {
        patch.variety(item.getVariety());
        changed = true;
      }
      if (differs(pair, item.getCalibre(), found.getCalibre(), false)) {
        patch.calibre(item.getCalibre());
        changed = true;
      }
      if (differs(pair, item.getPackFormat(), found.getPackFormat(), false)) {
        patch.packFormat(item.getPackFormat());
        changed = true;
      }
      if (differs(pair, item.getOriginCountry(), found.getOriginCountry(), true)) {
        patch.originCountry(item.getOriginCountry());
        changed = true;
      }
      if ((pair || item.getOrganic() != null) && !Objects.equals(item.getOrganic(), found.getOrganic())) {
        patch.organic(item.getOrganic());
        changed = true;
      }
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
   * <p>It is looked up by role and ERP code. If that finds nothing, the code is looked up once more
   * without the role: a company found that way (a supplier, a company with no roles, the
   * organization's own company) is never created over or changed, and the item fails with a {@link
   * SyncValidationException} naming it. ERP codes are unique in the organization and match any of a
   * company's codes, so more than one match is a safety net: an {@link AmbiguousLookupException}.
   * A missing company is created with that role and code ({@link SyncOutcome#CREATED}). An existing
   * one gets a patch of the name and country when they differ; the ERP code and {@code roles} are
   * never sent. Other spellings are added when the company does not know them yet and never
   * removed; the item is {@link SyncOutcome#UPDATED} only if a spelling was really added, as the
   * server folds spellings it already knows. If adding a spelling fails after the company was
   * written, the result is {@link SyncOutcome#FAILED} but still carries the company.
   *
   * <p>If the create fails with {@code company_exists}, the name or one of its spellings already
   * belongs to a company, and the company is looked up once more by code. This is how a company
   * Trackberry already knows from documents, but without this ERP code, shows up on the first run:
   * the error's message names the existing company, so set its ERP code once (in Trackberry, or
   * with {@code update_company}) and later runs find it.
   */
  public SyncResult<ErpCompany, Company> syncCompany(ErpCompany item) {
    return runCompany(item, false);
  }

  /**
   * {@link #syncCompany(ErpCompany)} for each item in order. A failure about one item is recorded
   * in its result; see the class documentation for the failures that abort the batch instead.
   */
  public List<SyncResult<ErpCompany, Company>> syncCompanies(List<ErpCompany> items) {
    List<SyncResult<ErpCompany, Company>> results = new ArrayList<>(items.size());
    for (ErpCompany item : items) results.add(runCompany(item, true));
    return results;
  }

  private SyncResult<ErpCompany, Company> runCompany(ErpCompany original, boolean batch) {
    Objects.requireNonNull(original, "item");
    Company[] reached = new Company[1];
    try {
      return doSyncCompany(trimmed(original), reached).withItem(original);
    } catch (TrackberryException e) {
      if (batch && !recordable(e)) throw e;
      return SyncResult.failed(original, reached[0], e);
    }
  }

  private SyncResult<ErpCompany, Company> doSyncCompany(ErpCompany item, Company[] reached) {
    if (item.getErpCode() == null) {
      throw new SyncValidationException("A company needs an erp_code");
    }

    Company current = findCompany(item);
    boolean created = false;
    boolean changed = false;
    if (current == null) {
      if (item.getName() == null) {
        throw new SyncValidationException("A company that does not exist yet needs a name to be created");
      }
      try {
        current = createCompany(buildCreate(item));
        created = true;
      } catch (TrackberryException e) {
        if (!"company_exists".equals(e.getCode())) throw e;
        try {
          current = findCompany(item);
        } catch (AmbiguousLookupException notUsable) {
          current = null;
        }
        if (current == null) throw e;
      }
    }
    reached[0] = current;

    if (!created) {
      // roles starts as an empty list in the generated model and would be sent as "roles": [],
      // wiping the company's roles (PATCH replaces the whole list). Null leaves it out of the body.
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
      // The ERP code is never patched: the server matches it ignoring case and keeps the stored spelling.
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
      int before = current.getAliases() == null ? 0 : current.getAliases().size();
      Company answer = addAlias(current.getId(), alias);
      if (answer != null) {
        current = answer;
        reached[0] = current;
        // The server folds spellings it already knows and answers without adding one.
        int after = answer.getAliases() == null ? 0 : answer.getAliases().size();
        if (after > before) changed = true;
      }
    }

    if (created) return SyncResult.created(item, current);
    return changed ? SyncResult.updated(item, current) : SyncResult.unchanged(item, current);
  }

  /** By role and code, then by code alone: a hit without the role is a conflict, never touched. */
  private Company findCompany(ErpCompany item) {
    Company found = lookupCompany(item.getRole().getValue(), item);
    if (found != null) return found;
    Company other = lookupCompany(null, item);
    if (other != null) {
      throw new SyncValidationException(
          "ERP code " + item.getErpCode() + " belongs to company " + other.getId()
              + ", which is not a " + item.getRole().getValue()
              + " (a company without that role): nothing was written");
    }
    return null;
  }

  private Company lookupCompany(String role, ErpCompany item) {
    CompanyList page;
    try {
      page =
          companies.listCompanies(
              CompaniesApi.APIListCompaniesRequest.newBuilder()
                  .role(role)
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
      throw new AmbiguousLookupException("company", "erp_code " + item.getErpCode(), ids);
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
   * Whether a failure is about the item (recorded in its result and the batch carries on) rather
   * than something that would fail every item (the batch aborts).
   */
  private static boolean recordable(TrackberryException e) {
    if (e instanceof AmbiguousLookupException || e instanceof SyncValidationException) return true;
    int status = e.getStatusCode();
    return status >= 400 && status < 500 && status != 401 && status != 403 && status != 429;
  }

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

  /** The item with every string trimmed and blank ones turned into null; aliases trimmed, blanks dropped. */
  private static ErpProduct trimmed(ErpProduct p) {
    return ErpProduct.builder()
        .sku(trim(p.getSku()))
        .description(trim(p.getDescription()))
        .unit(trim(p.getUnit()))
        .erpArticleNumber(trim(p.getErpArticleNumber()))
        .erpSubArticleNumber(trim(p.getErpSubArticleNumber()))
        .produce(trim(p.getProduce()))
        .variety(trim(p.getVariety()))
        .calibre(trim(p.getCalibre()))
        .packFormat(trim(p.getPackFormat()))
        .originCountry(trim(p.getOriginCountry()))
        .organic(p.getOrganic())
        .discontinued(p.isDiscontinued())
        .build();
  }

  private static ErpCompany trimmed(ErpCompany c) {
    ErpCompany.Builder builder =
        ErpCompany.builder()
            .erpCode(trim(c.getErpCode()))
            .name(trim(c.getName()))
            .country(trim(c.getCountry()))
            .role(c.getRole());
    for (String alias : c.getAliases()) {
      String trimmed = trim(alias);
      if (trimmed != null) builder.alias(trimmed);
    }
    return builder.build();
  }

  private static String trim(String value) {
    if (value == null) return null;
    // The server squishes whitespace in names, SKUs, descriptions and units: collapse runs here too.
    String stripped = value.strip().replaceAll("\\s+", " ");
    return stripped.isEmpty() ? null : stripped;
  }

  private static boolean hasErpNumbers(ErpProduct item) {
    return item.getErpArticleNumber() != null && item.getErpSubArticleNumber() != null;
  }

  private static boolean equalsIgnoreCase(String a, String b) {
    return a == null ? b == null : a.equalsIgnoreCase(b);
  }

  /** Lower-cased, with everything but Unicode letters and digits removed: how spellings are compared. */
  static String normalize(String name) {
    if (name == null) return "";
    return Normalizer.normalize(name, Normalizer.Form.NFC).toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]", "");
  }
}
