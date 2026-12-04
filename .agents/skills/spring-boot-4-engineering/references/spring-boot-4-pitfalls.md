# Spring Boot 4 & Infrastructure Pitfalls Reference

## 1. Jackson 2 vs. Jackson 3 (Spring Boot 4 Default)

| Concept | Legacy Boot 3.x (Avoid) | Spring Boot 4.x (Use) |
| :--- | :--- | :--- |
| **Databind Package** | `com.fasterxml.jackson.databind.*` | `tools.jackson.databind.*` |
| **Mapper Type** | `ObjectMapper` | `JsonMapper` |
| **Customizer Bean** | `Jackson2ObjectMapperBuilderCustomizer` | `JsonMapperBuilderCustomizer` |
| **Component / Mixin** | `@JsonComponent`, `@JsonMixin` | `@JacksonComponent`, `@JacksonMixin` |
| **YAML Properties** | `spring.jackson.read.*` / `write.*` | `spring.jackson.json.read.*` / `write.*` |

*(Note: Core annotations such as `@JsonProperty` and `@JsonIgnore` remain in `com.fasterxml.jackson.annotation`.)*

## 2. `springdoc-openapi` Compatibility
- Spring Boot 4 / Spring Framework 7 requires **`springdoc-openapi` v3.x** (`org.springdoc:springdoc-openapi-starter-webmvc-ui:3.x`). Do NOT use `2.x`, which fails on Boot 4 context startup.
- Verify `/v3/api-docs` loads cleanly in a `@SpringBootTest` or `@WebMvcTest` slice after controller changes.

## 3. Supabase Supavisor Port `5432` vs `6543`
- **Use Session Pooler (`*.pooler.supabase.com:5432`)** for both `spring.datasource` and `spring.flyway`. It provides an IPv4 endpoint (required on IPv4 PaaS hosts) and preserves session state for Hibernate and Flyway prepared statements.
- **Avoid Transaction Pooler (`:6543`)**: Causes `prepared statement "S_1" already exists` and Flyway lock/DDL crashes.
- **Avoid Direct Host (`db.<ref>.supabase.co:5432`)** on Koyeb unless IPv6 egress is explicitly confirmed.

## 4. Koyeb 512 MB JVM Flags
- Container entrypoint should cap heap and metaspace explicitly:
  `java -Xms128m -Xmx256m -XX:MaxMetaspaceSize=128m -XX:+UseSerialGC -XX:+ExitOnOutOfMemoryError -jar app.jar`
