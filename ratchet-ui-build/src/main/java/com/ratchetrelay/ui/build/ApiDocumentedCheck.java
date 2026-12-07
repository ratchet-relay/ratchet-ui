package com.ratchetrelay.ui.build;

import com.puppycrawl.tools.checkstyle.api.AbstractCheck;
import com.puppycrawl.tools.checkstyle.api.DetailAST;
import com.puppycrawl.tools.checkstyle.api.TokenTypes;
import java.util.Set;

/**
 * Every REST controller is in the OpenAPI document with words of its own: a {@code @RestController}
 * class has {@code @Tag}, and each of its methods mapped to a request ({@code @GetMapping},
 * {@code @PostMapping}, {@code @PutMapping}, {@code @PatchMapping}, {@code @DeleteMapping},
 * {@code @RequestMapping}) has {@code @Operation}. Annotations match by simple name.
 */
public final class ApiDocumentedCheck extends AbstractCheck {

  private static final int[] TOKENS = {TokenTypes.CLASS_DEF};

  private static final Set<String> MAPPINGS =
      Set.of(
          "GetMapping",
          "PostMapping",
          "PutMapping",
          "PatchMapping",
          "DeleteMapping",
          "RequestMapping");

  @Override
  public int[] getDefaultTokens() {
    return TOKENS.clone();
  }

  @Override
  public int[] getAcceptableTokens() {
    return TOKENS.clone();
  }

  @Override
  public int[] getRequiredTokens() {
    return TOKENS.clone();
  }

  @Override
  public void visitToken(DetailAST ast) {
    if (!has(ast, Set.of("RestController"))) {
      return;
    }

    if (!has(ast, Set.of("Tag"))) {
      log(ast, "a REST controller needs @Tag (the OpenAPI document groups its endpoints by it)");
    }

    DetailAST body = ast.findFirstToken(TokenTypes.OBJBLOCK);

    for (DetailAST m = body.getFirstChild(); m != null; m = m.getNextSibling()) {
      if (m.getType() == TokenTypes.METHOD_DEF
          && has(m, MAPPINGS)
          && !has(m, Set.of("Operation"))) {
        log(m, "an endpoint needs @Operation (its summary in the OpenAPI document)");
      }
    }
  }

  /** Whether a class or method carries one of the annotations, by simple name. */
  private static boolean has(DetailAST ast, Set<String> names) {
    DetailAST modifiers = ast.findFirstToken(TokenTypes.MODIFIERS);

    if (modifiers == null) {
      return false;
    }

    for (DetailAST a = modifiers.getFirstChild(); a != null; a = a.getNextSibling()) {
      if (a.getType() == TokenTypes.ANNOTATION && names.contains(simpleName(a))) {
        return true;
      }
    }

    return false;
  }

  /** An annotation's simple name: the last part of {@code @a.b.Name}. */
  private static String simpleName(DetailAST annotation) {
    DetailAST name = annotation.findFirstToken(TokenTypes.IDENT);

    if (name != null) {
      return name.getText();
    }

    DetailAST dot = annotation.findFirstToken(TokenTypes.DOT);
    return dot == null ? "" : dot.getLastChild().getText();
  }
}
