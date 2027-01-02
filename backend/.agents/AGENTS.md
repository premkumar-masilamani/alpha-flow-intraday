# AGENTS.md - Backend

## Commands
```bash
# Start Spring Boot app in dev mode (hot-reloading)
make dev

# Run full JUnit test suite
make test

# Run tests + generate JaCoCo coverage report
make coverage

# Run formatting, Checkstyle, PMD, and SpotBugs
make lint

# Reformat all Java codebase files using Spotless
make format
```

## Boundaries

### Always do
- Use `Short` for `tickers`, `market_holidays`, `special_trading_sessions`, `indicator_definitions`, and `live_quotes` IDs, and `Integer` for `prices`, `strategy_runs`, and `angel_one_scrips` IDs.
- Use `PaiseBigDecimalConverter` on `prices` and `live_quotes` OHLC fields (`INTEGER` paise in SQL, `BigDecimal` in Java), and `Integer` for `prices.volume`.
- Use `LocalDate` / `LocalDateTime` for dates.
- Enforce strict boundaries: `api` depends on `engine`, `persistence`, and `common`; `engine` depends on `persistence` and `common`; `persistence` depends on `common`; `common` is completely self-contained and can be used by all layers.
- Ensure all Java files contain exactly one Java type definition (only one class, record, interface, or enum per file) with no nested or extra package-private helper type definitions.
- Ensure all code (including tests and newly generated files) fully conforms to Checkstyle, PMD, and Spotless formatting rules. Fix code quality warnings in the source code rather than suppressing them.
- Use descriptive variable and parameter names: Always use full, readable domain names (e.g. `bucket` instead of `b`, `bar` instead of `b`, `dailyPrice` / `weeklyPrice` instead of `d` / `w`, `pivot` instead of `p`, `bucketWidth` instead of `w`, and descriptive lambda parameters like `match`, `candle`, `record`). Standard loop counters (`i`, `j`, `k`) are permitted for indexed loops.
- Structure conditional branching so the `if` block executes the primary business logic (happy path), while the `else` block handles error, warning, fallback, or insufficient data conditions (the `else` portion should handle the error/warning conditions; the `if` condition should do the actual logic).
- Fail fast immediately on application startup or execution if any required configuration, environment variable, or parameter is missing or unexpanded (e.g. `${VAR}`).
- Use Apache Commons Lang `StringUtils` (`org.apache.commons.lang3.StringUtils`) for string blank/empty checks instead of custom utility classes.
- Use `Map.ofEntries(Map.entry(...))` to construct immutable variable maps for template rendering and request payloads rather than mutating a `HashMap`.

### Ask first
- Adding third-party libraries/dependencies to `build.gradle`.

### Never do
- Bypass `BigDecimal` for price data types (never use `double` or `float`).
- Use JPA `ddl-auto` to generate schemas.
- Omit `@Column(length = N)` on Strings or `precision` / `scale` on BigDecimals.
- Use cryptic or single-letter variable names (such as `b`, `d`, `w`, `p`, `v`, `r`) for domain models, method parameters, or stream/lambda expressions.
- Place error, warning, or insufficient data handling inside the `if` block while relegating the actual business logic to the `else` block.
- Define default values for configuration variables, environment variables, entity fields, method parameters, or request parameters unless explicitly requested. Silent fallbacks and default property values are strictly forbidden.
- Add `isConfigured()` checks on config beans or services; required environment variables are mandatory and the application must fail to start if they are missing.
- Add empty `private ClassName() {}` constructors to static utility or constant classes unless needed by the application.
- Create duplicate singular and plural API client methods (e.g. `getMarketQuote` and `getMarketQuotes`); standardize on the plural batch version and pass `List.of(item)` for single-item lookups.

## Project Structure
```text
src/main/java/com/alphaflow/api/         # REST API layer (controllers, services, DTOs)
src/main/java/com/alphaflow/engine/      # Computation (downloaders, calculators, schedulers)
src/main/java/com/alphaflow/persistence/ # DB layer (JPA entities, repositories, enums)
src/main/java/com/alphaflow/common/      # Shared cross-cutting constants and enums
```

## Code Style
```java
// Entities require strict JPA mapping attributes
@Entity
@Table(name = "tickers")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class Ticker {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;
    
    @Column(precision = 18, scale = 4)
    private BigDecimal price;
}

// Sequenced Collections over list.get(0)
var first = list.getFirst();
var last = list.getLast();

// Spring AOP Proxy Fallback pattern
@Autowired @Lazy private MyService self;
public void execute() {
    MyService proxy = (self != null) ? self : this;
    proxy.transactionalMethod();
}

// Descriptive Variable Naming Conventions
for (Bucket bucket : buckets) {
    // 'bucket' instead of 'b'
}
for (PriceBar bar : bars) {
    // 'bar' instead of 'b'
}
// Descriptive lambda parameters
dailyBars.stream().map(dailyBar -> ...);
matches.stream().map(match -> ...);

// Standard loop counters permitted for indexed loops
for (int i = 0; i < bars.size(); i++) {
    // 'i', 'j', 'k' permitted
}

// Actual Logic / Happy Path in 'if', Error/Warning/Insufficient Data in 'else'
if (dailyBars.size() >= MIN_BARS) {
    log.info("Ticker {}: Timeframe {} - Calculating...", ticker.getTickerSymbol(), Timeframe.DAILY);
    LocalDate lastDailyDate = getLastComputedDate(ticker, Timeframe.DAILY);
    dailyRecomputeStartDate = calculateRecomputeStartDate(dailyBars, lastDailyDate);
    dailyMatches = computePatterns(dailyBars, dailyRecomputeStartDate);
} else {
    log.debug(
        "Ticker {}: Insufficient daily data points (found {}) to compute patterns.",
        ticker.getTickerSymbol(),
        dailyBars.size());
}
```

## Testing
- **Framework**: JUnit 5 + JaCoCo
- **Coverage threshold**: 100% line/branch coverage for non-DTO packages.
- **Mocking**: Use `@MockBean` / Mockito. Ensure no live database connections in unit tests.
- **Determinism**: Use `HISTORY_WINDOW` to parameterize offset calculations and avoid N+1 queries.

## API Design & Naming
- **Enum URL Parameters**: Use full lowercase words (e.g., `?timeframe=daily`) for readability.
- **Enum String Lookup via Enum Method**: Add a static `from(String)` method directly in the enum to convert string parameters (case-insensitively) to the enum, rather than maintaining separate `Converter<String, EnumType>` classes.
- **Endpoint Clarity**: Keep static config endpoints (e.g., `/api/indicator-definitions`) distinct from computed data endpoints (e.g., `/api/tickers/{symbol}/indicators`). Keep candle and live quote endpoints grouped under `PriceController` (`/api/tickers/{symbol}/candle` and `/api/tickers/{symbol}/quote`).

## Backend Architecture & Package Structure
- **Shared Domain Concepts**: Enums and classes used across multiple boundaries must reside in a shared package (e.g., `com.alphaflow.common.enums`) rather than a specific layer like `persistence`.
- **Algorithm Configurability & Clean Architecture**: Avoid littering with `@Value` annotations inside the core engine classes; instead, use a config class and inject it. Keep a single constructor on Spring `@Component` / `@Service` beans by injecting dedicated `@Configuration` classes (such as `ChartPatternConfig`) rather than adding overloaded constructors.
- **JPA Property Paths in JPQL**: Always use exact Java entity field names (e.g. `iv.indicatorDefinition.indicatorDefinitionId`) in `@Query` JPQL definitions rather than DB column names to avoid `QueryCreationException` on context startup.
- **DTO Isolation from Schema Renames**: When refactoring entity primary keys to `<entity>_id` formats, maintain existing DTO property names (e.g. `ChartPatternDto.id`) to avoid breaking frontend REST clients.
- **Atomic Bulk JPQL Deletes for Retention Cleanup**: Prefer `@Modifying @Query("DELETE FROM ...")` single-statement JPQL deletes over Spring Data derived deletion methods (such as `deleteByTickerAndPriceDateLessThan(...)`). Derived delete methods issue individual $N+1$ select queries followed by entity-by-entity deletions, whereas `@Modifying @Query` executes an atomic $O(1)$ database operation.
- **Window Filtering & Typical Price Boundary Calculations**: When filtering zone midpoint levels within a dynamic percentage window around price action, derive Typical Price ($TP = \frac{\text{high} + \text{low} + \text{close}}{3}$) from the reference candle at scale 12 (`RoundingMode.HALF_UP`). Validate `rangePct` for boundary safety (`rangePct > 0` and finite/non-NaN) and provide an unwindowed fallback when the reference candle is not present.
- **No Defaults for Config Variables or Request Parameters**: Never provide default values for configuration properties (in `@ConfigurationProperties` classes), environment variables, entity fields, or request parameters (`@RequestParam(defaultValue = ...)`) unless specifically mentioned and requested. Configuration properties must be declared without field initializers in Java classes and sourced explicitly from external configuration (`application.properties` / environment variables). Application startup and service execution must fail fast with descriptive exceptions if required configuration variables are missing or unexpanded.

## Technical Indicators & Mathematical Calculations
- **BigDecimal Math Precision & Stability**: When computing standard deviation or variance over sliding windows:
  - Protect standard deviation `.sqrt()` calculations with a scale-bounded `MathContext` (e.g., scale limit of `INTERNAL_SCALE + 4`) to ensure determinism and avoid decimal overflows.
  - Handle potential floating-point precision-based negative variance values by guarding them (e.g. check `variance.signum() < 0` and set to `BigDecimal.ZERO`).
  - Provide fallback calculations using unweighted Simple Moving Average and standard deviation when total volume or source values within a sliding window are zero to avoid division by zero.
- **Config Parameter Types Limit**: The `IndicatorParams` helper class parses and holds parameters inside a `Map<String, Integer>`, restricting indicator configuration inputs to integer types. To support fractional multipliers (like a standard deviation multiplier of 2.5), the parsing architecture would need significant refactoring; standard integer parameters (e.g. `2`) or defaults should be preferred.
- **O(1) Rolling Sum Calculations & Statistical Identity**: For rolling moving average and variance indicators (like Bollinger Bands), maintain rolling sums of elements, weighted values, and weighted squared values. This allows computing metrics in $O(1)$ time per bar by adding the new bar's terms and subtracting the old bar's terms as the window slides. Calculate variance using the statistical identity $Var(X) = E[X^2] - (E[X])^2$ to eliminate nested loop iterations.
- **Typical Price Calculation**: For indicators using representative price ranges, calculate Typical Price ($TP = \frac{\text{high} + \text{low} + \text{close}}{3}$) rather than Close prices, and perform all arithmetic at the internal scale of 12 decimal places.

## Build & Tooling
- **Stale Gradle Configuration Cache**: Spotless or other Gradle linting plugins might throw stale cache errors when local JVM parameters, toolchain configurations, or Gradle versions change. If a `Spotless JVM-local cache is stale` error is encountered, delete `.gradle/configuration-cache/` to resolve the cache corruption.
- **Java Toolchains Version Alignment**: Ensure the local system JDK aligns with the toolchain version configured in `build.gradle` (e.g., `JavaLanguageVersion.of(...)`). This avoids compiler/toolchain resolution errors during automated builds or static analysis.

## Business Rules (Multi-Market)
- US equities: `ticker_type = 'US-EQUITY'`, `currency = 'USD'`, `timezone = 'America/New_York'`.
- Indian equities: `ticker_type = 'IN-EQUITY'`, `currency = 'INR'`, `timezone = 'Asia/Kolkata'`. (Suffix `.NS` for NSE).
- Crypto: `ticker_type = 'CRYPTO'`, `currency = 'USD'`, `timezone = 'UTC'`.
- Commodities: `ticker_type = 'COMMODITY'`, `currency = 'USD'`, `timezone = 'America/New_York'`.

## Technical Analysis & S&R Engine
- **Decoupling False Breakout Forgiveness from Touch Scoring**: Forgiving a temporary breach (preventing premature invalidation) must not conflate with validating support/resistance strength. Reclaims should never award touch credits, and false breakouts must be capped per level lifecycle (`max-false-breakouts`) to prevent whipsawed chop ranges from persisting indefinitely.
- **Sequential Candle Boundary Anchoring**: In `computeBuckets`, the latest price candle (`bars.getLast()`) defines both the pivot anchor $P$ and linear bucket intervals $[Z_{\text{bottom}}, Z_{\text{top}}]$. Because the latest candle is also scanned during historical candle iteration, its price bounds evaluate against the computed zone boundaries.
- **Dynamic Bucket Safety & Memory Protection**: When deriving dynamic bucket counts ($k_{\text{up}}, k_{\text{down}}$) from historical price extremes ($\text{minPrice}, \text{maxPrice}$), penny stocks or wide split-adjusted historical ranges can generate thousands of granular intervals. Always cap bucket creation with a safety ceiling (`maxAllowedBuckets = 500`) configured via a dedicated configuration properties class (`SupportResistanceConfig`) to safeguard against heap exhaustion.
- **Touch Detection Branch Leanliness for 100% Branch Coverage**: Avoid mathematically redundant boundary checks in support and resistance touch/slice calculations (such as checking `bar.close() >= bucket.getBottom()` when `bar.low() >= bucket.getBottom()` is already guaranteed). Redundant boundary checks introduce unreachable branches in bytecode that prevent achieving 100% JaCoCo branch coverage.
- **Subroutine Validation Order**: In multi-step calculation flows (e.g. `saveSupportResistances`), perform caller-level `timeframe` validation before delegating to subroutines that also validate `timeframe` (e.g. `isAlreadyComputed`). Otherwise, the subroutine throws first, leaving the caller's terminal unsupported timeframe branch unreachable during testing.

## Market Calendars & Data Downloader Gating
- **Market Calendar & Downloader Gating Pattern**:
  - `DailyPriceRepository.findLatestPriceDatesForActiveTickers()` provides a single bulk JPQL query mapping `Ticker` to `LocalDate` (`1900-01-01` if no prices exist). Comparing `latestSavedDate >= expectedTradingDate` allows $O(1)$ memory checks per ticker, eliminating redundant HTTP calls and throttle sleeps.
  - Setting `endTs` to at least `expectedTradingDate.plusDays(1).atStartOfDay(marketZone).toEpochSecond()` (or `Instant.now()`) allows ingestion of finalized daily candles immediately after market cutoff, avoiding UTC start-of-day truncation limitations.
- **Downstream Pipeline Short-Circuiting**:
  - Downstream pipeline steps (weekly candles, support/resistance, candlestick patterns, chart patterns, indicators) should be conditionally bypassed when the daily ingestion step yields zero newly ingested rows across all tickers, logging the short-circuit duration cleanly.
- **JaCoCo Branch Coverage on Downloader Logic**:
  - Redundant guards in inner download methods (such as checking `startTs >= endTs` when caller gating already guarantees `latestSavedDate < expectedTradingDate`) introduce unreachable branches that violate the 100% JaCoCo branch coverage requirement. Placing gating cleanly at the caller loop level keeps inner methods branch-lean and fully coverable.
- **Startup In-Memory Cache for Static Reference Data**:
  - Preloading static multi-year holiday reference data from JPA repositories into an in-memory `Map<Country, Set<LocalDate>>` on application startup (`@PostConstruct`) prevents database contention in high-frequency downloader loops and allows static calendar helper methods to remain branch-lean with $O(1)$ memory lookups.
- **Market Session Checks in `MarketTradingCalendar`**:
  - Centralize market session open/close validation (`isMarketSessionOpen(...)`) inside `MarketTradingCalendar` alongside trading-day and holiday resolution rather than placing session checks in scheduler utility classes.

## Persistence Layer & Repository Hygiene
- **Repository Dead Method Cleanliness & Import Hygiene**: Regularly audit and prune dead Spring Data JPA derived query methods when services transition to specialized bulk queries or JPQL projections. When pruning unused repository methods, always remove now-unused imports (e.g., `java.util.List`, `java.util.Optional`, or unused Enums) to maintain strict Checkstyle and Spotless compliance.

## Notification Services & External HTTP Integration
- **Lightweight In-Memory Mocking for RestClient Testing**:
  - Prefer `com.sun.net.httpserver.HttpServer` with a wildcard root handler (`/`) for unit testing Spring Boot 3 `RestClient` components. This allows deterministic validation of query parameter URI encoding (`parse_mode`, `chat_id`, `text`), status code branches (200 OK, 4xx/5xx errors), and connection failures without live network calls, third-party wiremock servers, or booting the Spring ApplicationContext.
- **JaCoCo Branch Coverage in Enum Parsers & Dynamic URL Construction**:
  - In static `from(String)` enum parsers, avoid checking both `status.name().equals(normalized)` and `status.value.equalsIgnoreCase(normalized)` when `normalized` is already uppercased. Since `name()` and uppercase `value` are identical strings, the second condition is unreachable in bytecode and penalizes branch coverage; check `status.name().equals(normalized)` directly.
  - When dynamically augmenting query strings, branch on `if (resolved.contains("?"))` upfront rather than checking `if (!resolved.contains("?"))` sequentially across multiple parameter evaluations. Sequential checks create unreachable `else` branches in bytecode if an earlier evaluation already appended query parameters.
- **PMD Static Analysis & Code Smells**:
  - Explicitly annotate single-abstract-method service interfaces with `@FunctionalInterface` to comply with PMD's `ImplicitFunctionalInterface` rule.
  - Always provide an explicit character set (e.g. `StandardCharsets.UTF_8`) to `String.getBytes(...)` in tests and network handlers to conform to PMD's `RelianceOnDefaultCharset` check.
- **Notification Delivery Status**:
  - Strategy notification dispatch status and strategy-specific JSONB state are preserved directly on `strategy_runs` (`notification` and `state`) rather than maintaining separate `strategy_states` or `notification_logs` tables.
- **FreeMarker Markdown Template Hygiene**:
  - Keep FreeMarker `.md` notification templates free of inline `<#if ...>` directives when `${...}` placeholders are present, because IDE Markdown LaTeX parsers treat text between `$` symbols as math mode and flag `#` as a macro parameter error.
  - Keep `TelegramNotificationService.escape(...)` directly inside `TelegramNotificationService` rather than in a separate single-method helper class.

## Real-Time Market Data & Live Quote Pipelines
- **Self-Contained Market-Hours Schedulers**:
  - Resolve the current market time (`ZonedDateTime.now(MarketConfig.IST_ZONE)`) directly inside the scheduled method (`MarketScheduler.runLiveQuoteUpdate()`) rather than passing time parameters through intermediate methods.
- **Once-Per-Session State Initialization in Strategies**:
  - In stateful strategies (`Bounce70pStrategy`), fetch previous trading day reference data (`fetchPreviousTradingDayData` returning `Optional<PriceBar>`) inside the `stateMap.compute(...)` initialization block and pass the expanded `PriceBar` fields into the `Bounce70pStrategyState` constructor. Never query the database on every minute tick after the session state is initialized.
- **Interface-Level Strategy Execution Mode**:
  - Declare live and backtest eligibility on `Strategy.getExecutionMode()` with `StrategyExecutionMode` (`LIVE_ONLY`, `BACKTEST_ONLY`, `BOTH`, `NONE`).
  - `StrategyExecutionService` checks `isLiveEnabled()` in `executeLiveStrategies()` and `isBacktestEnabled()` in `runStrategyForTicker(...)`.
  - `StrategyApiService` maps `StrategySummaryDto.backtestEligible` from `isBacktestEnabled()` to keep REST clients compatible.
- **Late-Session Gating and Multi-Day 15M Synthesis (`Reversal411Strategy`)**:
  - Gate late-session strategies inside `execute(...)` (such as `15:15:00` to `15:30:00` IST) before querying the database, synthesize prior daily Open and Close prices from `prices` once per session in `stateMap`, and set `strategy_runs.notification` to `true` after dispatch to prevent duplicate alerts.
- **15M Bucket Gating and Indicator Read Parity (`TripleSuperTrendStrategy`)**:
  - Gate live `execute(...)` calls from the 1-minute WebSocket `live_quotes` pipeline to 15-minute IST bucket transitions so each finalized candle and `indicator_values` row evaluates once.
  - Use `IndicatorValueRepository.findSeriesBetween(...)` in `backtestSession(...)` for single-query bulk loading, and use `findLatestByTickerIdAndEndTime(...)` for cold-start regime warm-up.
  - Fill `ST3` magnet `TP` exits at `min(Open, ST3)` for `SHORT` and `max(Open, ST3)` for `LONG` so overnight gap opens record accurate exit prices.
- **In-Progress Candle Synthesis from Snapshot Quotes**:
  - When combining finalized candles from `prices` with the latest quote snapshot from `live_quotes`, merge whenever `candles.isEmpty()` or the quote timestamp is after the latest candle's timestamp (`liveQuote.getQuoteTime().isAfter(candles.getLast().priceDate())`). Floor the quote timestamp in the ticker's market timezone to the 15-minute boundary (`(minute / 15) * 15`). Append a new candle when the bucket exceeds the latest closed candle's timestamp, or update `high`/`low`/`close` in-place when matching the latest bucket.
- **Batched Live Quote Polling and Bulk Upsert**:
  - Partition active ticker tokens into 50-token chunks (`MAX_QUOTE_BATCH_SIZE = 50`) for `AngelOneClient.getMarketQuotes`. Load existing rows with `LiveQuoteRepository.findByTickerIn` and persist all updates with one `saveAll` call.
- **Angel One WebSocket v2 Mode 1 (`LTP`) Streaming**:
  - Use Java 27 `HttpClient` WebSocket (`AngelOneWebSocketClient`) with `AngelOneBinaryTickParser` and `AngelOneLiveQuoteCache` to stream NSE `LTP` ticks in Mode 1.
  - Synchronize `AngelOneAuthManager.getValidFeedToken()` alongside `getValidJwtToken()` to keep session tokens consistent.
  - Log an error when the WebSocket is disconnected, and fall back to REST `getMarketQuotes` only for stale or missing tokens.
- **Chunked Backfill Contiguity and Transaction Scope**:
  - Return `null` from `AngelOneClient.getCandleData` on API or network failures, and return an empty list on `status: true` with empty or `null` `data`.
  - Stop the 200-day chunk loop in `AngelOneClient.fetch15mCandles` on the first `null` chunk to preserve contiguous prefix checkpoints.
  - Keep `AngelOneDownloader.downloadAndPersistPrices` free of outer `@Transactional` annotations so each ticker persists independently without holding database connections across HTTP calls.

## Derivatives & Options Analytics
- **Angel One Scrip Master Strike Price Scaling**:
  - In Angel One's `OpenAPIScripMaster.json`, option strike prices are expressed in paise (multiplied by 100, e.g. `2540000.00` for strike `25400`). Always normalize option strikes upon parsing by dividing by 100 before computing intrinsic value, time value, or matching against spot prices.
- **Batch Market Quote Lookups over Option Greeks API**:
  - Select NIFTY option contracts using live quotes fetched via the batch `AngelOneClient.getMarketQuotes(exchange, symbolTokens)` API and compute intrinsic value and time value directly from spot price, strike price, and LTP without calling the external Option Greeks API.
- **SpotBugs REC_CATCH_EXCEPTION with Spring RestClient and Jackson**:
  - Catching `Exception` when a try block only invokes `RestClient` (throwing unchecked `RestClientException`) and Jackson `ObjectMapper.readTree` (throwing `JsonProcessingException`) triggers SpotBugs `REC_CATCH_EXCEPTION`. In accordance with AGENTS.md rules to fix warnings without suppressing, catch `(RestClientException | JsonProcessingException e)` explicitly.
- **Streaming Scrip Master Persistence and JaCoCo Try-With-Resources**:
  - Stream `OpenAPIScripMaster.json` through `RestClient.exchange` and Jackson `JsonParser` without caching instruments in memory, and purge stale `angel_one_scrips` rows only after stream parsing succeeds.
  - Use `try { ... } finally { parser.close(); }` instead of `try (JsonParser parser = ...)` when targeting 100% JaCoCo branch coverage, because Java 27 emits an unreachable null-check branch at the `try-with-resources` closing brace.

