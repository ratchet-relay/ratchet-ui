package com.ratchetrelay.ui;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Holds every JSON answer of the API that a test receives to the committed OpenAPI document ({@code
 * ratchet-ui-frontend/openapi.json}), which the frontend's types come from: a property the document
 * marks required is there, a property is null only where its schema takes null, a property the
 * document does not name is not sent, and the basic types match. A problem answer is held to the
 * {@code Problem} schema; any other JSON answer to the operation and status the document names,
 * which must give it a body. A missed {@code @Nullable} on a response component therefore fails the
 * test that first meets the null.
 */
public final class ApiShapes {

  /** The committed document, from this module's directory (the tests' working directory). */
  private static final Path DOCUMENT = Path.of("..", "ratchet-ui-frontend", "openapi.json");

  private static final JsonMapper JSON = JsonMapper.builder().build();
  private static final Pattern VARIABLE = Pattern.compile("\\{[^/}]+}");

  private static JsonNode document;

  private ApiShapes() {}

  /**
   * Checks one answer; does nothing for a path outside {@code /api} or an answer that is not JSON.
   *
   * @param method the request's method
   * @param path the request's path, without the query
   * @param status the answer's status
   * @param contentType the answer's content type
   * @param body the answer's body
   * @throws AssertionError when the answer does not match the document
   */
  public static void check(
      String method, String path, int status, String contentType, String body) {
    if (!path.startsWith("/api/")
        || body == null
        || body.isBlank()
        || !contentType.contains("json")) {
      return;
    }

    JsonNode schema =
        contentType.startsWith("application/problem+json")
            ? ref("#/components/schemas/Problem")
            : documented(method, path, status);
    List<String> problems = new ArrayList<>();

    if (schema == null) {
      problems.add("the document gives this answer no JSON body");
    } else {
      check(JSON.readTree(body), schema, "$", problems);
    }

    if (!problems.isEmpty()) {
      String answer = method + " " + path + " " + status;
      throw new AssertionError(answer + " does not match openapi.json: " + problems + "; " + body);
    }
  }

  /** The schema of a non-problem JSON answer, or null when the document names none. */
  private static JsonNode documented(String method, String path, int status) {
    JsonNode operation = operation(method, path);

    if (operation == null) {
      return null;
    }

    JsonNode answer = operation.path("responses").path(Integer.toString(status));
    JsonNode content = answer.path("content");

    for (Map.Entry<String, JsonNode> media : content.properties()) {
      if (media.getKey().contains("json") || media.getKey().equals("*/*")) {
        return media.getValue().path("schema");
      }
    }

    return null;
  }

  /** The operation for a request: a literal path first, else the template with fewest variables. */
  private static JsonNode operation(String method, String path) {
    JsonNode best = null;
    int fewest = Integer.MAX_VALUE;

    for (Map.Entry<String, JsonNode> p : document().path("paths").properties()) {
      String template = p.getKey();
      int variables = (int) VARIABLE.matcher(template).results().count();
      String regex = VARIABLE.matcher(Pattern.quote(template)).replaceAll("\\\\E[^/]+\\\\Q");

      if (variables < fewest && path.matches(regex) && p.getValue().has(lower(method))) {
        best = p.getValue().get(lower(method));
        fewest = variables;
      }
    }

    return best;
  }

  private static void check(JsonNode value, JsonNode schema, String at, List<String> problems) {
    JsonNode s = resolve(schema);

    if (s.has("oneOf")) {
      checkChoice(value, s, at, problems);
      return;
    }

    if (value.isNull()) {
      if (!types(s).isEmpty() && !types(s).contains("null")) {
        problems.add(at + " is null");
      }

      return;
    }

    if (!typeMatches(value, types(s))) {
      problems.add(at + " is " + value.getNodeType() + ", not " + types(s));
    } else if (value.isArray() && s.has("items")) {
      for (int i = 0; i < value.size(); i++) {
        check(value.get(i), s.get("items"), at + "[" + i + "]", problems);
      }
    } else if (value.isObject()) {
      checkObject(value, s, at, problems);
    }
  }

  /** A {@code oneOf}: null when a branch takes null, else the one other branch. */
  private static void checkChoice(JsonNode value, JsonNode s, String at, List<String> problems) {
    List<JsonNode> others = new ArrayList<>();
    boolean takesNull = false;

    for (JsonNode branch : s.get("oneOf")) {
      if (types(resolve(branch)).contains("null")) {
        takesNull = true;
      } else {
        others.add(branch);
      }
    }

    if (value.isNull()) {
      if (!takesNull) {
        problems.add(at + " is null");
      }
    } else if (others.size() == 1) {
      check(value, others.get(0), at, problems);
    }
  }

  private static void checkObject(JsonNode value, JsonNode s, String at, List<String> problems) {
    JsonNode properties = s.path("properties");

    for (JsonNode name : s.path("required")) {
      if (!value.has(name.asString())) {
        problems.add(at + "." + name.asString() + " is missing");
      }
    }

    for (Map.Entry<String, JsonNode> p : value.properties()) {
      String where = at + "." + p.getKey();

      if (properties.has(p.getKey())) {
        check(p.getValue(), properties.get(p.getKey()), where, problems);
      } else if (s.has("additionalProperties")) {
        check(p.getValue(), s.get("additionalProperties"), where, problems);
      } else if (s.has("properties")) {
        problems.add(where + " is not in the document");
      }
    }
  }

  private static boolean typeMatches(JsonNode value, List<String> types) {
    if (types.isEmpty()) {
      return true;
    }

    for (String t : types) {
      boolean matches =
          switch (t) {
            case "string" -> value.isString();
            case "integer" -> value.isIntegralNumber();
            case "number" -> value.isNumber();
            case "boolean" -> value.isBoolean();
            case "array" -> value.isArray();
            case "object" -> value.isObject();
            default -> false;
          };

      if (matches) {
        return true;
      }
    }

    return false;
  }

  /** A schema's types: {@code type} as a string or a list, empty when it names none (any value). */
  private static List<String> types(JsonNode schema) {
    JsonNode type = schema.path("type");
    List<String> types = new ArrayList<>();

    if (type.isString()) {
      types.add(type.asString());
    }

    for (JsonNode t : type) {
      types.add(t.asString());
    }

    if (types.isEmpty() && schema.has("properties")) {
      types.add("object");
    }

    return types;
  }

  private static JsonNode resolve(JsonNode schema) {
    return schema.has("$ref") ? ref(schema.get("$ref").asString()) : schema;
  }

  private static JsonNode ref(String ref) {
    String name = ref.substring("#/components/schemas/".length());
    return document().path("components").path("schemas").path(name);
  }

  private static String lower(String method) {
    return method.toLowerCase(Locale.ROOT);
  }

  private static synchronized JsonNode document() {
    if (document == null) {
      try {
        document = JSON.readTree(Files.readString(DOCUMENT, StandardCharsets.UTF_8));
      } catch (IOException e) {
        throw new UncheckedIOException("no " + DOCUMENT, e);
      }
    }

    return document;
  }
}
