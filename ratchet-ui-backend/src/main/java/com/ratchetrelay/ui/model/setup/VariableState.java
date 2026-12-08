package com.ratchetrelay.ui.model.setup;

import java.util.Optional;

/**
 * A {@link VariableSetting} as the wizard shows it: the variable in use, whether it is set, and
 * where from. Never the value.
 */
public final class VariableState {

  private final String name;
  private final boolean set;
  private final VariableSource source;

  /**
   * @param name the variable, or null (a property, or nothing)
   * @param set whether a value is there
   * @param source where it comes from
   */
  public VariableState(String name, boolean set, VariableSource source) {
    this.name = name;
    this.set = set;
    this.source = source;
  }

  /**
   * @return the variable, empty for a property or nothing
   */
  public Optional<String> name() {
    return Optional.ofNullable(name);
  }

  /**
   * @return whether a value is there
   */
  public boolean isSet() {
    return set;
  }

  /**
   * @return where it comes from
   */
  public VariableSource source() {
    return source;
  }

  @Override
  public String toString() {
    return "VariableState{" + name + ", set=" + set + ", " + source + "}";
  }
}
