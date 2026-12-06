package com.trackberry;

import static com.trackberry.StubServer.error;
import static com.trackberry.StubServer.json;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.trackberry.client.model.Company;
import com.trackberry.client.model.Product;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ErpSyncTest {
  static final ObjectMapper MAPPER = new ObjectMapper();

  StubServer server;
  Trackberry trackberry;
  ErpSync sync;

  @BeforeEach
  void start() throws Exception {
    server = new StubServer();
    trackberry = server.client(new ArrayList<Duration>());
    sync = trackberry.erpSync();
  }

  @AfterEach
  void stop() {
    server.close();
  }

  // Fixtures: only the fields the sync reads. `more` is extra JSON members after the sku.
  static String product(String id, String sku, String more) {
    return "{\"object\":\"product\",\"id\":\"" + id + "\",\"sku\":\"" + sku + "\"" + more + "}";
  }

  static String productList(boolean hasMore, String... items) {
    return "{\"object\":\"list\",\"data\":[" + String.join(",", items) + "],\"has_more\":" + hasMore + "}";
  }

  static String company(String id, String name, String more) {
    return "{\"object\":\"company\",\"id\":\"" + id + "\",\"name\":\"" + name + "\"" + more + "}";
  }

  static String companyList(boolean hasMore, String... items) {
    return productList(hasMore, items);
  }

  JsonNode body(int index) throws Exception {
    return MAPPER.readTree(server.request(index).bodyText());
  }

  static JsonNode tree(String text) throws Exception {
    return MAPPER.readTree(text);
  }

  static ErpProduct.Builder pear() {
    return ErpProduct.builder().sku("PEAR-11049-21").erpArticleNumber("11049").erpSubArticleNumber("21");
  }

  // ---------------------------------------------------------------- products

  @Test
  void productLookupBySkuHasNoStatusFilterAndCreatesWithOnlyTheGivenAttributes() throws Exception {
    server.answer(
        json(200, productList(false)),
        json(201, product("prd_1", "PEAR-1", ",\"description\":\"Pears\"")));

    SyncResult<ErpProduct, Product> result = sync.syncProduct(
        ErpProduct.builder().sku("PEAR-1").description("Pears").unit("kg").produce("pear").build());

    assertEquals(SyncOutcome.CREATED, result.getOutcome());
    assertEquals("prd_1", result.getEntity().getId());
    assertFalse(result.isFailed());
    assertNull(result.getError());

    assertEquals("GET", server.request(0).method);
    assertEquals("/api/v1/products", server.request(0).path);
    assertTrue(server.request(0).query.contains("sku=PEAR-1"), server.request(0).query);
    assertTrue(server.request(0).query.contains("limit=2"), server.request(0).query);
    assertFalse(server.request(0).query.contains("status"), server.request(0).query);
    assertFalse(server.request(0).query.contains("erp_article_number"), server.request(0).query);

    assertEquals("POST", server.request(1).method);
    assertEquals(tree("{\"sku\":\"PEAR-1\",\"description\":\"Pears\",\"unit\":\"kg\",\"produce\":\"pear\"}"), body(1));
    assertNotNull(server.request(1).header("Idempotency-Key"));
  }

  @Test
  void productLookupByErpNumbersAndCreateSendsAllFiveAttributesExplicitly() throws Exception {
    server.answer(
        json(200, productList(false)), json(200, productList(false)),
        json(201, product("prd_1", "PEAR-11049-21", "")));

    SyncResult<ErpProduct, Product> result = sync.syncProduct(pear().produce("pear").originCountry("PE").build());

    assertEquals(SyncOutcome.CREATED, result.getOutcome());
    // The pair finds nothing, so the SKU is tried before creating.
    assertTrue(server.request(1).query.contains("sku=PEAR-11049-21"), server.request(1).query);
    String query = server.request(0).query;
    assertTrue(query.contains("erp_article_number=11049"), query);
    assertTrue(query.contains("erp_sub_article_number=21"), query);
    assertFalse(query.contains("sku="), query);
    assertFalse(query.contains("status"), query);

    JsonNode created = body(2);
    assertEquals("PEAR-11049-21", created.get("sku").asText());
    assertTrue(created.get("erp_article_number").isTextual());
    assertEquals("11049", created.get("erp_article_number").asText());
    assertEquals("21", created.get("erp_sub_article_number").asText());
    assertEquals("pear", created.get("produce").asText());
    assertEquals("PE", created.get("origin_country").asText());
    for (String nullable : List.of("variety", "calibre", "pack_format", "organic")) {
      assertTrue(created.has(nullable), nullable + " must be sent explicitly: " + created);
      assertTrue(created.get(nullable).isNull(), nullable);
    }
    assertFalse(created.has("description"));
    assertFalse(created.has("unit"));
  }

  @Test
  void productUpdatedPatchesOnlyTheFieldsThatDiffer() throws Exception {
    String stored = product("prd_7", "PEAR-11049-21",
        ",\"description\":\"Old\",\"unit\":\"kg\",\"erp_article_number\":\"11049\",\"erp_sub_article_number\":\"21\""
            + ",\"produce\":\"pear\",\"origin_country\":\"PE\",\"variety\":null,\"calibre\":null,\"pack_format\":null"
            + ",\"organic\":null,\"discontinued_at\":null");
    server.answer(json(200, productList(false, stored)), json(200, product("prd_7", "PEAR-11049-21", ",\"description\":\"New\"")));

    // produce and country differ only by case: not a change.
    SyncResult<ErpProduct, Product> result = sync.syncProduct(
        pear().description("New").unit("kg").produce("PEAR").originCountry("pe").build());

    assertEquals(SyncOutcome.UPDATED, result.getOutcome());
    assertEquals(2, server.requests.size());
    assertEquals("PATCH", server.request(1).method);
    assertEquals("/api/v1/products/prd_7", server.request(1).path);
    assertEquals(tree("{\"description\":\"New\"}"), body(1));
    assertNotNull(server.request(1).header("Idempotency-Key"));
  }

  @Test
  void withErpNumbersANullAttributeClearsTheStoredOne() throws Exception {
    String stored = product("prd_7", "PEAR-11049-21",
        ",\"erp_article_number\":\"11049\",\"erp_sub_article_number\":\"21\",\"produce\":\"pear\""
            + ",\"variety\":\"Conference\",\"discontinued_at\":null");
    server.answer(json(200, productList(false, stored)), json(200, stored));

    SyncResult<ErpProduct, Product> result = sync.syncProduct(pear().produce("pear").build());

    assertEquals(SyncOutcome.UPDATED, result.getOutcome());
    JsonNode patch = body(1);
    assertEquals(1, patch.size(), patch.toString());
    assertTrue(patch.has("variety") && patch.get("variety").isNull(), patch.toString());
  }

  @Test
  void withoutErpNumbersANullAttributeLeavesTheStoredOne() throws Exception {
    String stored = product("prd_7", "PEAR-1", ",\"produce\":\"pear\",\"variety\":\"Conference\",\"discontinued_at\":null");
    server.answer(json(200, productList(false, stored)));

    SyncResult<ErpProduct, Product> result = sync.syncProduct(ErpProduct.builder().sku("PEAR-1").build());

    assertEquals(SyncOutcome.UNCHANGED, result.getOutcome());
    assertEquals(1, server.requests.size());
  }

  @Test
  void productUnchangedSendsNoPatch() throws Exception {
    String stored = product("prd_7", "PEAR-11049-21",
        ",\"description\":\"Pears\",\"erp_article_number\":\"11049\",\"erp_sub_article_number\":\"21\""
            + ",\"produce\":\"pear\",\"origin_country\":\"PE\",\"discontinued_at\":null");
    server.answer(json(200, productList(false, stored)));

    SyncResult<ErpProduct, Product> result =
        sync.syncProduct(pear().description("Pears").produce("pear").originCountry("PE").build());

    assertEquals(SyncOutcome.UNCHANGED, result.getOutcome());
    assertEquals("prd_7", result.getEntity().getId());
    assertEquals(1, server.requests.size());
    assertEquals("GET", server.request(0).method);
  }

  @Test
  void aDiscontinuedItemFlagsTheStoredProductDiscontinued() throws Exception {
    String stored = product("prd_7", "PEAR-11049-21",
        ",\"erp_article_number\":\"11049\",\"erp_sub_article_number\":\"21\",\"discontinued_at\":null");
    server.answer(json(200, productList(false, stored)), json(200, stored));

    SyncResult<ErpProduct, Product> result = sync.syncProduct(pear().discontinued(true).build());

    assertEquals(SyncOutcome.UPDATED, result.getOutcome());
    assertEquals(tree("{\"discontinued\":true}"), body(1));
  }

  @Test
  void anActiveItemReinstatesAStoredDiscontinuedProduct() throws Exception {
    String stored = product("prd_7", "PEAR-11049-21",
        ",\"erp_article_number\":\"11049\",\"erp_sub_article_number\":\"21\",\"discontinued_at\":\"2026-11-01T00:00:00Z\"");
    server.answer(json(200, productList(false, stored)), json(200, stored));

    SyncResult<ErpProduct, Product> result = sync.syncProduct(pear().build());

    assertEquals(SyncOutcome.UPDATED, result.getOutcome());
    assertEquals(tree("{\"discontinued\":false}"), body(1));
  }

  @Test
  void aDiscontinuedItemThatIsAbsentCreatesNothing() throws Exception {
    server.answer(json(200, productList(false)), json(200, productList(false)));

    SyncResult<ErpProduct, Product> result = sync.syncProduct(pear().discontinued(true).build());

    assertEquals(SyncOutcome.UNCHANGED, result.getOutcome());
    assertNull(result.getEntity());
    assertEquals(2, server.requests.size());
    assertEquals("GET", server.request(0).method);
    assertEquals("GET", server.request(1).method);
  }

  @Test
  void anAmbiguousProductLookupFailsWithoutWriting() throws Exception {
    server.answer(json(200, productList(false,
        product("prd_1", "PEAR-11049-21", ",\"discontinued_at\":\"2026-11-01T00:00:00Z\""),
        product("prd_2", "PEAR-11049-21", ",\"discontinued_at\":null"))));

    SyncResult<ErpProduct, Product> result = sync.syncProduct(pear().build());

    assertEquals(SyncOutcome.FAILED, result.getOutcome());
    AmbiguousLookupException e = assertInstanceOf(AmbiguousLookupException.class, result.getError());
    assertEquals(List.of("prd_1", "prd_2"), e.getMatchingIds());
    assertEquals("ambiguous_lookup", e.getCode());
    assertTrue(e.getMessage().contains("prd_1") && e.getMessage().contains("prd_2"), e.getMessage());
    assertNull(result.getEntity());
    assertEquals(1, server.requests.size());
    assertThrows(AmbiguousLookupException.class, result::throwIfFailed);
  }

  @Test
  void hasMoreIsAmbiguousToo() throws Exception {
    server.answer(json(200, productList(true, product("prd_1", "PEAR-1", ""))));

    SyncResult<ErpProduct, Product> result = sync.syncProduct(ErpProduct.builder().sku("PEAR-1").build());

    assertInstanceOf(AmbiguousLookupException.class, result.getError());
    assertEquals(1, server.requests.size());
  }

  @Test
  void invalidProductsFailLocallyWithoutAnyRequest() {
    SyncResult<ErpProduct, Product> none = sync.syncProduct(ErpProduct.builder().description("x").build());
    SyncResult<ErpProduct, Product> half = sync.syncProduct(ErpProduct.builder().sku("A").erpArticleNumber("11049").build());
    SyncResult<ErpProduct, Product> other = sync.syncProduct(ErpProduct.builder().sku("A").erpSubArticleNumber("21").build());

    for (SyncResult<ErpProduct, Product> result : List.of(none, half, other)) {
      assertEquals(SyncOutcome.FAILED, result.getOutcome());
      assertInstanceOf(SyncValidationException.class, result.getError());
      assertEquals(0, result.getError().getStatusCode());
    }
    assertEquals(0, server.requests.size());
  }

  @Test
  void creatingWithErpNumbersButNoSkuFailsLocallyAfterTheLookup() {
    server.answer(json(200, productList(false)));

    SyncResult<ErpProduct, Product> result =
        sync.syncProduct(ErpProduct.builder().erpArticleNumber("11049").erpSubArticleNumber("21").build());

    assertInstanceOf(SyncValidationException.class, result.getError());
    assertEquals(1, server.requests.size());
  }

  @Test
  void aProductExistsErrorOnCreateLooksUpAgainAndContinuesAsPresent() throws Exception {
    String stored = product("prd_7", "PEAR-1", ",\"description\":\"Old\",\"discontinued_at\":null");
    server.answer(
        json(200, productList(false)),
        error(400, "invalid_request_error", "product_exists", "A product with SKU PEAR-1 exists (prd_7)"),
        json(200, productList(false, stored)),
        json(200, product("prd_7", "PEAR-1", ",\"description\":\"New\"")));

    SyncResult<ErpProduct, Product> result =
        sync.syncProduct(ErpProduct.builder().sku("PEAR-1").description("New").build());

    assertEquals(SyncOutcome.UPDATED, result.getOutcome());
    assertEquals(4, server.requests.size());
    assertEquals("GET", server.request(2).method);
    assertEquals("PATCH", server.request(3).method);
    assertEquals(tree("{\"description\":\"New\"}"), body(3));
  }

  @Test
  void aProductExistsErrorWithNothingFoundOnTheSecondLookupFailsWithTheOriginalError() {
    server.answer(
        json(200, productList(false)),
        error(400, "invalid_request_error", "product_exists", "exists"),
        json(200, productList(false)));

    SyncResult<ErpProduct, Product> result = sync.syncProduct(ErpProduct.builder().sku("PEAR-1").build());

    assertEquals(SyncOutcome.FAILED, result.getOutcome());
    assertInstanceOf(InvalidRequestException.class, result.getError());
    assertEquals("product_exists", result.getError().getCode());
    assertEquals(3, server.requests.size());
  }

  @Test
  void aBatchCarriesOnAfterAFailedItem() {
    server.answer(
        json(200, productList(false)), json(201, product("prd_1", "A-1", "")),
        json(200, productList(false)), error(400, "invalid_request_error", "invalid_parameter", "bad produce"),
        json(200, productList(false)), json(201, product("prd_3", "C-3", "")));
    List<ErpProduct> items = List.of(
        ErpProduct.builder().sku("A-1").build(),
        ErpProduct.builder().sku("B-2").produce("nonsense").build(),
        ErpProduct.builder().sku("C-3").build());

    List<SyncResult<ErpProduct, Product>> results = sync.syncProducts(items);

    assertEquals(
        List.of(SyncOutcome.CREATED, SyncOutcome.FAILED, SyncOutcome.CREATED),
        results.stream().map(SyncResult::getOutcome).collect(Collectors.toList()));
    for (int i = 0; i < items.size(); i++) assertEquals(items.get(i), results.get(i).getItem());
    assertEquals("invalid_parameter", results.get(1).getError().getCode());
    assertEquals(400, results.get(1).getError().getStatusCode());
    assertEquals("prd_3", results.get(2).getEntity().getId());
    assertEquals(6, server.requests.size());
  }

  @Test
  void aProductFoundBySkuAfterThePairMissGetsTheNumbersAndAllFiveAttributes() throws Exception {
    String stored = product("prd_7", "PEAR-11049-21", ",\"produce\":null,\"discontinued_at\":null");
    server.answer(
        json(200, productList(false)), json(200, productList(false, stored)), json(200, stored));

    SyncResult<ErpProduct, Product> result = sync.syncProduct(pear().produce("pear").build());

    assertEquals(SyncOutcome.UPDATED, result.getOutcome());
    assertEquals(3, server.requests.size());
    assertTrue(server.request(0).query.contains("erp_article_number=11049"), server.request(0).query);
    assertTrue(server.request(1).query.contains("sku=PEAR-11049-21"), server.request(1).query);
    assertEquals("PATCH", server.request(2).method);
    assertEquals("/api/v1/products/prd_7", server.request(2).path);
    JsonNode patch = body(2);
    assertEquals("11049", patch.get("erp_article_number").asText());
    assertEquals("21", patch.get("erp_sub_article_number").asText());
    assertEquals("pear", patch.get("produce").asText());
    for (String nullable : List.of("variety", "calibre", "pack_format", "origin_country", "organic")) {
      assertTrue(patch.has(nullable) && patch.get(nullable).isNull(), nullable + ": " + patch);
    }
    assertFalse(patch.has("sku"));
  }

  @Test
  void aProductExistsErrorLooksUpBySkuNotByThePair() {
    String stored = product("prd_7", "PEAR-11049-21",
        ",\"erp_article_number\":\"11049\",\"erp_sub_article_number\":\"21\",\"produce\":\"pear\",\"discontinued_at\":null");
    server.answer(
        json(200, productList(false)), json(200, productList(false)),
        error(400, "invalid_request_error", "product_exists", "exists (prd_7)"),
        json(200, productList(false, stored)));

    SyncResult<ErpProduct, Product> result = sync.syncProduct(pear().produce("pear").build());

    assertEquals(SyncOutcome.UNCHANGED, result.getOutcome());
    assertEquals(4, server.requests.size());
    assertTrue(server.request(3).query.contains("sku=PEAR-11049-21"), server.request(3).query);
    assertFalse(server.request(3).query.contains("erp_article_number"), server.request(3).query);
  }

  @Test
  void aFailedPatchStillCarriesTheFoundProduct() {
    String stored = product("prd_7", "PEAR-1", ",\"description\":\"Old\",\"discontinued_at\":null");
    server.answer(
        json(200, productList(false, stored)),
        error(422, "invalid_request_error", "invalid_parameter", "bad"));

    SyncResult<ErpProduct, Product> result =
        sync.syncProduct(ErpProduct.builder().sku("PEAR-1").description("New").build());

    assertEquals(SyncOutcome.FAILED, result.getOutcome());
    assertNotNull(result.getEntity());
    assertEquals("prd_7", result.getEntity().getId());
  }

  @Test
  void aBatchAbortsOnAnAuthenticationError() {
    server.answer(error(401, "authentication_error", "invalid_token", "bad token"));

    assertThrows(AuthenticationException.class, () -> sync.syncProducts(List.of(
        ErpProduct.builder().sku("A-1").build(), ErpProduct.builder().sku("B-2").build())));
    assertEquals(1, server.requests.size());
  }

  @Test
  void aBatchAbortsOnATransportError() throws Exception {
    // Nothing listens on the port of a server that was closed: the connection is refused.
    String closed;
    try (StubServer gone = new StubServer()) {
      closed = gone.baseUrl();
    }
    ErpSync noRetries = Trackberry.builder().token("tb_test_token").baseUrl(closed).maxRetries(0).build().erpSync();

    assertThrows(ApiConnectionException.class, () -> noRetries.syncCompanies(List.of(
        ErpCompany.builder().erpCode("C-1").name("Acme Produce").build(),
        ErpCompany.builder().erpCode("C-2").name("Example Fruit").build())));
  }

  @Test
  void aSingleItemReturnsAnAuthenticationErrorAsAFailedResult() {
    server.answer(error(401, "authentication_error", "invalid_token", "bad token"));

    SyncResult<ErpProduct, Product> result = sync.syncProduct(ErpProduct.builder().sku("A-1").build());

    assertInstanceOf(AuthenticationException.class, result.getError());
  }

  @Test
  void aBatchDoesNotSwallowAnInterrupt() {
    Thread.currentThread().interrupt();
    try {
      assertThrows(java.util.concurrent.CancellationException.class,
          () -> sync.syncProducts(List.of(ErpProduct.builder().sku("A-1").build())));
      assertTrue(Thread.currentThread().isInterrupted());
    } finally {
      Thread.interrupted();
    }
  }

  // --------------------------------------------------------------- companies

  @Test
  void aCompanyIsCreatedWithItsRoleCodeCountryAndMissingAliases() throws Exception {
    server.answer(
        json(200, companyList(false)), json(200, companyList(false)),
        json(201, company("cmp_1", "Acme Produce", ",\"country\":\"ES\",\"erp_code\":\"C-1001\",\"aliases\":[]")),
        json(200, company("cmp_1", "Acme Produce", ",\"aliases\":[\"Acme Produce S.L.\"]")));

    SyncResult<ErpCompany, Company> result = sync.syncCompany(ErpCompany.builder()
        .erpCode("C-1001").name("Acme Produce").country("ES")
        .alias("Acme Produce S.L.").alias("ACME PRODUCE").alias("  ").build());

    assertEquals(SyncOutcome.CREATED, result.getOutcome());
    assertEquals("cmp_1", result.getEntity().getId());
    assertEquals(4, server.requests.size());

    // Nothing with the role, then the code alone, before creating.
    assertFalse(server.request(1).query.contains("role="), server.request(1).query);
    assertTrue(server.request(1).query.contains("erp_code=C-1001"), server.request(1).query);
    assertEquals("GET", server.request(0).method);
    assertEquals("/api/v1/companies", server.request(0).path);
    assertTrue(server.request(0).query.contains("role=customer"), server.request(0).query);
    assertTrue(server.request(0).query.contains("erp_code=C-1001"), server.request(0).query);
    assertTrue(server.request(0).query.contains("limit=2"), server.request(0).query);

    assertEquals("POST", server.request(2).method);
    assertEquals(
        tree("{\"name\":\"Acme Produce\",\"roles\":[\"customer\"],\"erp_code\":\"C-1001\",\"country\":\"ES\"}"), body(2));

    assertEquals("POST", server.request(3).method);
    assertEquals("/api/v1/companies/cmp_1/aliases", server.request(3).path);
    assertEquals(tree("{\"name\":\"Acme Produce S.L.\"}"), body(3));
  }

  @Test
  void aSupplierIsLookedUpAndCreatedWithTheSupplierRole() throws Exception {
    server.answer(json(200, companyList(false)), json(200, companyList(false)), json(201, company("cmp_2", "Sample Growers", "")));

    SyncResult<ErpCompany, Company> result = sync.syncCompany(
        ErpCompany.builder().role(CompanyRole.SUPPLIER).erpCode("S-77").name("Sample Growers").build());

    assertEquals(SyncOutcome.CREATED, result.getOutcome());
    assertTrue(server.request(0).query.contains("role=supplier"), server.request(0).query);
    assertEquals(tree("{\"name\":\"Sample Growers\",\"roles\":[\"supplier\"],\"erp_code\":\"S-77\"}"), body(2));
  }

  @Test
  void aCompanyIsUpdatedWithOnlyItsDifferingNameAndCountry() throws Exception {
    String stored = company("cmp_1", "Acme Produce Old", ",\"country\":\"FR\",\"erp_code\":\"C-1001\",\"aliases\":[]");
    server.answer(json(200, companyList(false, stored)), json(200, company("cmp_1", "Acme Produce", ",\"country\":\"ES\"")));

    SyncResult<ErpCompany, Company> result = sync.syncCompany(
        ErpCompany.builder().erpCode("C-1001").name("Acme Produce").country("ES").build());

    assertEquals(SyncOutcome.UPDATED, result.getOutcome());
    assertEquals(2, server.requests.size());
    assertEquals("PATCH", server.request(1).method);
    assertEquals("/api/v1/companies/cmp_1", server.request(1).path);
    JsonNode patch = body(1);
    assertEquals(tree("{\"name\":\"Acme Produce\",\"country\":\"ES\"}"), patch);
    assertFalse(patch.has("roles"));
  }

  @Test
  void aCompanyWhoseCodeDiffersOnlyByCaseIsUnchanged() {
    String stored = company("cmp_1", "Acme Produce", ",\"country\":\"ES\",\"erp_code\":\"c-1001\",\"aliases\":[]");
    server.answer(json(200, companyList(false, stored)));

    SyncResult<ErpCompany, Company> result = sync.syncCompany(
        ErpCompany.builder().erpCode("C-1001").name("Acme Produce").country("es").build());

    assertEquals(SyncOutcome.UNCHANGED, result.getOutcome());
    assertEquals(1, server.requests.size());
  }

  @Test
  void aMatchOnANonDefaultErpCodeIsUsedAsIs() {
    String stored = company("cmp_1", "Acme Produce",
        ",\"erp_code\":\"C-0001\",\"erp_codes\":[{\"id\":\"ec_1\",\"code\":\"C-0001\",\"default\":true},"
            + "{\"id\":\"ec_2\",\"code\":\"C-1001\",\"default\":false}],\"aliases\":[]");
    server.answer(json(200, companyList(false, stored)));

    SyncResult<ErpCompany, Company> result =
        sync.syncCompany(ErpCompany.builder().erpCode("C-1001").name("Acme Produce").build());

    assertEquals(SyncOutcome.UNCHANGED, result.getOutcome());
    assertEquals(1, server.requests.size());
  }

  @Test
  void aCodeThatBelongsToACompanyWithoutTheRoleFailsWithoutWriting() {
    String supplier = company("cmp_9", "Sample Growers", ",\"roles\":[\"supplier\"],\"erp_code\":\"C-1001\"");
    server.answer(json(200, companyList(false)), json(200, companyList(false, supplier)));

    SyncResult<ErpCompany, Company> result =
        sync.syncCompany(ErpCompany.builder().erpCode("C-1001").name("Acme Produce").build());

    assertEquals(SyncOutcome.FAILED, result.getOutcome());
    assertInstanceOf(SyncValidationException.class, result.getError());
    assertTrue(result.getError().getMessage().contains("cmp_9"), result.getError().getMessage());
    assertEquals(2, server.requests.size());
    assertFalse(server.request(1).query.contains("role="), server.request(1).query);
  }

  @Test
  void anAliasThatDiffersOnlyByCaseOfNonAsciiLettersSendsNothing() {
    String stored = company("cmp_1", "Acme Produce", ",\"erp_code\":\"C-1001\",\"aliases\":[\"Pe\u00f1a Example Fruit\"]");
    server.answer(json(200, companyList(false, stored)));

    SyncResult<ErpCompany, Company> result =
        sync.syncCompany(ErpCompany.builder().erpCode("C-1001").alias("PE\u00d1A EXAMPLE FRUIT").build());

    assertEquals(SyncOutcome.UNCHANGED, result.getOutcome());
    assertEquals(1, server.requests.size());
  }

  @Test
  void anAliasTheServerFoldsIntoAKnownSpellingLeavesTheItemUnchanged() {
    String stored = company("cmp_1", "Acme Produce", ",\"erp_code\":\"C-1001\",\"aliases\":[\"Acme Produce S.L.\"]");
    server.answer(json(200, companyList(false, stored)), json(200, stored));

    SyncResult<ErpCompany, Company> result = sync.syncCompany(
        ErpCompany.builder().erpCode("C-1001").alias("Acme Produce Sociedad Limitada").build());

    assertEquals(SyncOutcome.UNCHANGED, result.getOutcome());
    assertEquals(2, server.requests.size());
    assertEquals("POST", server.request(1).method);
  }

  @Test
  void inputsAreTrimmedAndBlankOnesCountAsAbsent() {
    String stored = company("cmp_1", "Acme Produce", ",\"erp_code\":\"C-1001\",\"aliases\":[]");
    server.answer(json(200, companyList(false, stored)));

    SyncResult<ErpCompany, Company> company = sync.syncCompany(
        ErpCompany.builder().erpCode("  C-1001 ").name(" Acme Produce ").country("   ").alias("   ").build());

    assertEquals(SyncOutcome.UNCHANGED, company.getOutcome());
    assertTrue(server.request(0).query.contains("erp_code=C-1001"), server.request(0).query);

    String product = product("prd_7", "PEAR-1", ",\"description\":\"Pears\",\"discontinued_at\":null");
    server.answer(json(200, productList(false, product)));

    SyncResult<ErpProduct, Product> result =
        sync.syncProduct(ErpProduct.builder().sku(" PEAR-1 ").description("Pears ").unit("  ").build());

    assertEquals(SyncOutcome.UNCHANGED, result.getOutcome());
    assertTrue(server.request(1).query.contains("sku=PEAR-1"), server.request(1).query);
    assertEquals(2, server.requests.size());
  }

  @Test
  void aCompanyThatAlreadyMatchesSendsNothing() throws Exception {
    String stored = company("cmp_1", "Acme Produce",
        ",\"country\":\"ES\",\"erp_code\":\"C-1001\",\"aliases\":[\"Acme Produce S.L.\"]");
    server.answer(json(200, companyList(false, stored)));

    SyncResult<ErpCompany, Company> result = sync.syncCompany(ErpCompany.builder()
        .erpCode("C-1001").name("Acme Produce").country("es")
        .aliases(List.of("ACME PRODUCE SL", "acme-produce")).build());

    assertEquals(SyncOutcome.UNCHANGED, result.getOutcome());
    assertEquals("cmp_1", result.getEntity().getId());
    assertEquals(1, server.requests.size());
  }

  @Test
  void aNewAliasOnAnExistingCompanyIsAddedAndCountsAsUpdated() throws Exception {
    String stored = company("cmp_1", "Acme Produce", ",\"erp_code\":\"C-1001\",\"aliases\":[\"Acme Produce S.L.\"]");
    server.answer(
        json(200, companyList(false, stored)),
        json(200, company("cmp_1", "Acme Produce", ",\"aliases\":[\"Acme Produce S.L.\",\"Acme\"]")));

    SyncResult<ErpCompany, Company> result = sync.syncCompany(
        ErpCompany.builder().erpCode("C-1001").alias("Acme Produce S.L.").alias("Acme").build());

    assertEquals(SyncOutcome.UPDATED, result.getOutcome());
    assertEquals(2, server.requests.size());
    assertEquals("POST", server.request(1).method);
    assertEquals("/api/v1/companies/cmp_1/aliases", server.request(1).path);
    assertEquals(tree("{\"name\":\"Acme\"}"), body(1));
  }

  @Test
  void anAmbiguousCompanyLookupFailsWithoutWriting() {
    server.answer(json(200, companyList(false, company("cmp_1", "Acme Produce", ""), company("cmp_2", "Acme Produce", ""))));

    SyncResult<ErpCompany, Company> result =
        sync.syncCompany(ErpCompany.builder().erpCode("C-1001").name("Acme Produce").build());

    assertEquals(SyncOutcome.FAILED, result.getOutcome());
    AmbiguousLookupException e = assertInstanceOf(AmbiguousLookupException.class, result.getError());
    assertEquals(List.of("cmp_1", "cmp_2"), e.getMatchingIds());
    assertEquals(1, server.requests.size());
  }

  @Test
  void aBlankErpCodeFailsLocallyAndANewCompanyNeedsAName() {
    SyncResult<ErpCompany, Company> blank = sync.syncCompany(ErpCompany.builder().erpCode(" ").name("Acme Produce").build());
    assertInstanceOf(SyncValidationException.class, blank.getError());
    assertEquals(0, server.requests.size());

    server.answer(json(200, companyList(false)), json(200, companyList(false)));
    SyncResult<ErpCompany, Company> nameless = sync.syncCompany(ErpCompany.builder().erpCode("C-1001").build());
    assertInstanceOf(SyncValidationException.class, nameless.getError());
    assertEquals(2, server.requests.size());
  }

  @Test
  void aCompanyExistsErrorOnCreateLooksUpAgainByCode() throws Exception {
    String stored = company("cmp_1", "Acme Produce", ",\"country\":\"ES\",\"erp_code\":\"C-1001\",\"aliases\":[]");
    server.answer(
        json(200, companyList(false)), json(200, companyList(false)),
        error(400, "invalid_request_error", "company_exists", "Acme Produce exists (cmp_1)"),
        json(200, companyList(false, stored)));

    SyncResult<ErpCompany, Company> result = sync.syncCompany(
        ErpCompany.builder().erpCode("C-1001").name("Acme Produce").country("ES").build());

    assertEquals(SyncOutcome.UNCHANGED, result.getOutcome());
    assertEquals("cmp_1", result.getEntity().getId());
    assertEquals(4, server.requests.size());
  }

  @Test
  void aCompanyExistsErrorWithNothingFoundFailsWithTheOriginalError() {
    server.answer(
        json(200, companyList(false)), json(200, companyList(false)),
        error(400, "invalid_request_error", "company_exists", "exists"),
        json(200, companyList(false)), json(200, companyList(false)));

    SyncResult<ErpCompany, Company> result =
        sync.syncCompany(ErpCompany.builder().erpCode("C-1001").name("Acme Produce").build());

    assertEquals(SyncOutcome.FAILED, result.getOutcome());
    assertEquals("company_exists", result.getError().getCode());
    assertEquals(5, server.requests.size());
  }

  @Test
  void aCompanyExistsErrorWhoseCodeBelongsToACompanyWithoutTheRoleFailsWithTheConflict() {
    String supplier = company("cmp_9", "Sample Growers", ",\"roles\":[\"supplier\"],\"erp_code\":\"C-1001\"");
    server.answer(
        json(200, companyList(false)), json(200, companyList(false)),
        error(400, "invalid_request_error", "company_exists", "exists"),
        json(200, companyList(false)), json(200, companyList(false, supplier)));

    SyncResult<ErpCompany, Company> result =
        sync.syncCompany(ErpCompany.builder().erpCode("C-1001").name("Acme Produce").build());

    assertEquals(SyncOutcome.FAILED, result.getOutcome());
    assertInstanceOf(SyncValidationException.class, result.getError());
    assertTrue(result.getError().getMessage().contains("cmp_9"), result.getError().getMessage());
    assertEquals(5, server.requests.size());
  }

  @Test
  void aDecomposedAliasMatchesAStoredPrecomposedOne() {
    String stored = company("cmp_1", "Acme Produce", ",\"erp_code\":\"C-1001\",\"aliases\":[\"Pe\u00f1a Example Fruit\"]");
    server.answer(json(200, companyList(false, stored)));

    SyncResult<ErpCompany, Company> result =
        sync.syncCompany(ErpCompany.builder().erpCode("C-1001").alias("Pen\u0303a Example Fruit").build());

    assertEquals(SyncOutcome.UNCHANGED, result.getOutcome());
    assertEquals(1, server.requests.size());
  }

  @Test
  void innerWhitespaceRunsAreCollapsedLikeTheServerDoes() {
    String stored = company("cmp_1", "Acme Produce Ltd", ",\"erp_code\":\"C-1001\",\"aliases\":[]");
    server.answer(json(200, companyList(false, stored)));

    SyncResult<ErpCompany, Company> company =
        sync.syncCompany(ErpCompany.builder().erpCode("C-1001").name("Acme   Produce \t Ltd").build());

    assertEquals(SyncOutcome.UNCHANGED, company.getOutcome());
    assertEquals(1, server.requests.size());

    String avocado = product("prd_7", "HASS-1", ",\"description\":\"Hass avocado\",\"discontinued_at\":null");
    server.answer(json(200, productList(false, avocado)));

    SyncResult<ErpProduct, Product> product =
        sync.syncProduct(ErpProduct.builder().sku("HASS-1").description("Hass  avocado").build());

    assertEquals(SyncOutcome.UNCHANGED, product.getOutcome());
    assertEquals(2, server.requests.size());
  }

  @Test
  void aBatchAbortsOnA500() {
    server.answer(error(500, "api_error", "internal_error", "boom"));
    ErpSync noRetries = Trackberry.builder().token("tb_test_token").baseUrl(server.baseUrl()).maxRetries(0).build().erpSync();

    assertThrows(TrackberryException.class, () -> noRetries.syncProducts(List.of(
        ErpProduct.builder().sku("A-1").build(), ErpProduct.builder().sku("B-2").build())));
    assertEquals(1, server.requests.size());
  }

  @Test
  void aBatchAbortsOnA403() {
    server.answer(error(403, "permission_error", "insufficient_scope", "read only"));

    assertThrows(PermissionException.class, () -> sync.syncProducts(List.of(
        ErpProduct.builder().sku("A-1").build(), ErpProduct.builder().sku("B-2").build())));
    assertEquals(1, server.requests.size());
  }

  @Test
  void aBatchAbortsOnA429LeftAfterTheRetries() {
    server.answer(error(429, "rate_limit_error", "rate_limited", "slow down"));
    ErpSync noRetries = Trackberry.builder().token("tb_test_token").baseUrl(server.baseUrl()).maxRetries(0).build().erpSync();

    assertThrows(RateLimitException.class, () -> noRetries.syncProducts(List.of(
        ErpProduct.builder().sku("A-1").build(), ErpProduct.builder().sku("B-2").build())));
    assertEquals(1, server.requests.size());
  }

  @Test
  void anAliasThatFailsAfterTheCreateFailsTheItemButKeepsTheCompany() {
    server.answer(
        json(200, companyList(false)), json(200, companyList(false)),
        json(201, company("cmp_1", "Acme Produce", ",\"aliases\":[]")),
        error(400, "invalid_request_error", "alias_taken", "Another company goes by that spelling"));

    SyncResult<ErpCompany, Company> result = sync.syncCompany(
        ErpCompany.builder().erpCode("C-1001").name("Acme Produce").alias("Acme").build());

    assertEquals(SyncOutcome.FAILED, result.getOutcome());
    assertEquals("alias_taken", result.getError().getCode());
    assertNotNull(result.getEntity());
    assertEquals("cmp_1", result.getEntity().getId());
  }

  @Test
  void aCompanyBatchCarriesOnAfterAFailedItem() {
    server.answer(
        json(200, companyList(false)), json(200, companyList(false)),
        error(400, "invalid_request_error", "invalid_parameter", "bad country"),
        json(200, companyList(false)), json(200, companyList(false)),
        json(201, company("cmp_2", "Example Fruit", "")));

    List<SyncResult<ErpCompany, Company>> results = sync.syncCompanies(List.of(
        ErpCompany.builder().erpCode("C-1").name("Acme Produce").country("Spain").build(),
        ErpCompany.builder().erpCode("C-2").name("Example Fruit").build()));

    assertEquals(SyncOutcome.FAILED, results.get(0).getOutcome());
    assertEquals(SyncOutcome.CREATED, results.get(1).getOutcome());
    assertEquals("C-2", results.get(1).getItem().getErpCode());
  }
}
