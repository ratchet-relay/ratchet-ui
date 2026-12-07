package com.ratchetrelay.ui.config;

import com.ratchetrelay.ui.dto.common.ProblemResponse;
import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.servers.Server;
import java.util.List;
import java.util.Map;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The OpenAPI document's frame (served only with {@code ratchet.ui.api-docs.enabled}): its title,
 * license and a relative server, and the problem-details body on every error answer. The
 * controllers' {@code @Tag}, {@code @Operation} and {@code @ApiResponse} annotations say the rest;
 * an error answer is annotated with its status and when it happens, and gets its body here. Errors
 * any endpoint may answer (401 and 403 from Spring Security, 503 from setup and recovery mode) are
 * said once, in the document's description, not on each endpoint.
 */
@Configuration(proxyBeanMethods = false)
public class OpenApiConfiguration {

  /** The problem-details media type. */
  static final String PROBLEM_JSON = "application/problem+json";

  /**
   * The API's version in the document: fixed, so a release does not change the document the
   * frontend is built from.
   */
  static final String API_VERSION = "1";

  @Bean
  OpenAPI openApi() {
    Info info =
        new Info()
            .title("Ratchet UI")
            .version(API_VERSION)
            .description(
                """
                The REST API of the Ratchet UI. JSON; errors are RFC 9457 problem details. \
                Sessions use a cookie; every call but GET sends the CSRF token from the \
                XSRF-TOKEN cookie in the X-XSRF-TOKEN header. Any endpoint may also answer 401 \
                (not signed in), 403 (not allowed), 503 with no reason (setup is not \
                finished), 503 `recovery` (recovery mode) and 503 `cluster-step` (setup waits \
                for the first cluster); only answers particular to an endpoint are listed with \
                it.\
                """)
            .license(new License().name("AGPL-3.0-only"));
    return new OpenAPI().info(info).servers(List.of(new Server().url("/")));
  }

  @Bean
  OpenApiCustomizer problemBodies() {
    return OpenApiConfiguration::addProblemBodies;
  }

  /**
   * Adds the {@code Problem} schema and gives every 4xx and 5xx answer that schema as {@code
   * application/problem+json} (in place of what springdoc guesses from the method's return type),
   * and takes the guessed body off every 204.
   *
   * @param api the document
   */
  static void addProblemBodies(OpenAPI api) {
    if (api.getComponents() == null) {
      api.setComponents(new Components());
    }

    Components components = api.getComponents();
    ModelConverters.getInstance().readAll(ProblemResponse.class).forEach(components::addSchemas);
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
