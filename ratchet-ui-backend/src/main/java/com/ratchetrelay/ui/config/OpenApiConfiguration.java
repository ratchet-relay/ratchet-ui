package com.ratchetrelay.ui.config;

import com.ratchetrelay.ui.dto.common.ProblemResponse;
import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.Paths;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import io.swagger.v3.oas.models.servers.Server;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springdoc.core.customizers.JavaNullablePropertyCustomizer;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.info.BuildProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The OpenAPI document's frame (served only with {@code ratchet.ui.api-docs.enabled}): its title,
 * license, version and a relative server, and the problem-details body on every error answer. The
 * controllers' {@code @Tag}, {@code @Operation} and {@code @ApiResponse} annotations say the rest;
 * an error answer is annotated with its status and when it happens, and gets its body here. Errors
 * any endpoint may answer (401 and 403 from Spring Security, 503 from setup and recovery mode) are
 * said once, in the document's description, not on each endpoint. Sign-out, which Spring Security's
 * logout filter answers and no controller declares, is added here.
 */
@Configuration(proxyBeanMethods = false)
public class OpenApiConfiguration {

  /** The problem-details media type. */
  static final String PROBLEM_JSON = "application/problem+json";

  /**
   * Sign-out's path, answered by Spring Security's logout filter ({@code SecurityConfiguration}).
   */
  static final String SIGN_OUT = "/api/session/logout";

  /** The version when the build left no build information (a run from an IDE). */
  static final String NO_VERSION = "development";

  /**
   * The document's frame. Its version is the application's: the frontend and the API are released
   * together, in one jar.
   */
  @Bean
  OpenAPI openApi(ObjectProvider<BuildProperties> build) {
    BuildProperties properties = build.getIfAvailable();
    String version = properties == null ? NO_VERSION : properties.getVersion();
    Info info =
        new Info()
            .title("Ratchet UI")
            .version(version)
            .description(
                """
                The REST API of the Ratchet UI. JSON; errors are RFC 9457 problem details, \
                with a `reason` in lower camel case. \
                Sessions use a cookie; every call but GET sends the CSRF token from the \
                XSRF-TOKEN cookie in the X-XSRF-TOKEN header. Any endpoint may also answer 401 \
                `notSignedIn`, 403 (not allowed), 503 with no reason (setup is not \
                finished), 503 `tls` (setup waits for the TLS step), 503 `noDatabase` (setup \
                waits for the database step), 503 `recovery` (recovery mode) and 503 \
                `clusterStep` (setup waits for the first cluster); only answers particular to an \
                endpoint are listed with it.\
                """)
            .license(new License().name("AGPL-3.0-only"));
    return new OpenAPI().info(info).servers(List.of(new Server().url("/")));
  }

  /**
   * The problem bodies first, so {@link #markRequired} covers the {@code Problem} schema too. The
   * {@code Problem} schema is read with springdoc's nullable step (present whenever the document is
   * served), so its {@code @Nullable} components take {@code null} as the controllers' bodies do.
   */
  @Bean
  OpenApiCustomizer problemBodiesAndRequiredProperties(
      ObjectProvider<JavaNullablePropertyCustomizer> nullable) {
    return api -> {
      ModelConverters converters = new ModelConverters(true);
      nullable.ifAvailable(converters::addConverter);
      addSignOut(api);
      addProblemBodies(api, converters);
      markRequired(api);
    };
  }

  /**
   * Adds {@code POST /api/session/logout}: Spring Security's logout filter answers it, so no
   * controller declares it. It answers 204 with or without a session; without the CSRF token, 403.
   *
   * @param api the document
   */
  static void addSignOut(OpenAPI api) {
    if (api.getPaths() == null) {
      api.setPaths(new Paths());
    }

    ApiResponses responses =
        new ApiResponses().addApiResponse("204", new ApiResponse().description("Signed out."));
    Operation signOut =
        new Operation()
            .tags(List.of("Session"))
            .summary("Sign out")
            .description("Ends the session, signed in or not; its data key goes with it.")
            .operationId("logout")
            .responses(responses);
    api.getPaths().addPathItem(SIGN_OUT, new PathItem().post(signOut));
  }

  /**
   * Marks every property of every schema required unless it is nullable: a DTO component that may
   * be null or left out carries {@code @Nullable} (springdoc then lets the property's schema take
   * {@code null}), every other one is always there.
   *
   * @param api the document
   */
  static void markRequired(OpenAPI api) {
    if (api.getComponents() == null || api.getComponents().getSchemas() == null) {
      return;
    }

    for (Schema<?> schema : api.getComponents().getSchemas().values()) {
      markRequired(schema);
    }
  }

  private static void markRequired(Schema<?> schema) {
    if (schema.getProperties() == null) {
      return;
    }

    List<String> required = new ArrayList<>();

    for (String name : schema.getProperties().keySet()) {
      Schema<?> property = schema.getProperties().get(name);

      if (!nullable(property)) {
        required.add(name);
      }
    }

    schema.setRequired(required.isEmpty() ? null : required);
  }

  /**
   * Whether a property's schema takes {@code null}: its types name {@code null} (OpenAPI 3.1), it
   * says {@code nullable}, or it is a {@code oneOf} with a {@code null} branch (a nullable
   * reference).
   */
  private static boolean nullable(Schema<?> property) {
    if (Boolean.TRUE.equals(property.getNullable()) || takesNull(property)) {
      return true;
    }

    if (property.getOneOf() != null) {
      for (Schema<?> choice : property.getOneOf()) {
        if (takesNull(choice)) {
          return true;
        }
      }
    }

    return false;
  }

  private static boolean takesNull(Schema<?> schema) {
    return (schema.getTypes() != null && schema.getTypes().contains("null"))
        || "null".equals(schema.getType());
  }

  /**
   * Adds the {@code Problem} schema and gives every 4xx and 5xx answer that schema as {@code
   * application/problem+json} (in place of what springdoc guesses from the method's return type),
   * and takes the guessed body off every 204.
   *
   * @param api the document
   * @param converters what reads the {@code Problem} schema
   */
  static void addProblemBodies(OpenAPI api, ModelConverters converters) {
    if (api.getComponents() == null) {
      api.setComponents(new Components());
    }

    Components components = api.getComponents();
    converters.readAll(ProblemResponse.class).forEach(components::addSchemas);
    Schema<?> problem = new Schema<>().$ref("#/components/schemas/Problem");
    Content body = new Content().addMediaType(PROBLEM_JSON, new MediaType().schema(problem));

    if (api.getPaths() == null) {
      return;
    }

    for (PathItem path : api.getPaths().values()) {
      for (Operation operation : path.readOperations()) {
        addProblemBody(operation, body);
      }
    }
  }

  private static void addProblemBody(Operation operation, Content body) {
    if (operation.getResponses() == null) {
      return;
    }

    for (Map.Entry<String, ApiResponse> e : operation.getResponses().entrySet()) {
      if (e.getKey().startsWith("4") || e.getKey().startsWith("5")) {
        e.getValue().setContent(body);
      } else if ("204".equals(e.getKey())) {
        e.getValue().setContent(null);
      }
    }
  }
}
