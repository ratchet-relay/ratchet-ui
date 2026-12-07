package com.ratchetrelay.ui.support;

/**
 * The form of a value the REST API sends or takes from an enum constant: lower camel case ({@code
 * FIRST_ACCOUNT} is {@code firstAccount}), so a browser uses it as is. Problem reasons, setup step
 * ids and banner kinds take it; path segments stay in kebab case.
 */
public final class ApiNames {

  private ApiNames() {}

  /**
   * @param value the constant
   * @return its name in lower camel case
   */
  public static String of(Enum<?> value) {
    StringBuilder out = new StringBuilder();
    boolean upper = false;

    for (char c : value.name().toCharArray()) {
      if (c == '_') {
        upper = true;
      } else {
        out.append(upper ? c : Character.toLowerCase(c));
        upper = false;
      }
    }

    return out.toString();
  }
}
