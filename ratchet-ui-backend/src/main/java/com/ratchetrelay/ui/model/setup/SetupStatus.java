package com.ratchetrelay.ui.model.setup;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Where setup stands: the steps in this install's order, each step's state, and the next one. */
public final class SetupStatus {

  private final InstallState state;
  private final List<SetupStep> order;
  private final Map<SetupStep, StepState> states;
  private final Blocked blocked;

  /**
   * @param state where the install stands
   * @param order every step, in this install's order
   * @param states the state of every step
   */
  public SetupStatus(InstallState state, List<SetupStep> order, Map<SetupStep, StepState> states) {
    this(state, order, states, null);
  }

  /**
   * @param state where the install stands
   * @param order every step, in this install's order
   * @param states the state of every step
   * @param blocked why nothing but the status is served, or null
   */
  public SetupStatus(
      InstallState state,
      List<SetupStep> order,
      Map<SetupStep, StepState> states,
      Blocked blocked) {
    if (order.size() != SetupStep.values().length || !states.keySet().containsAll(order)) {
      throw new IllegalArgumentException("every step needs a place and a state");
    }

    this.state = state;
    this.order = List.copyOf(order);
    this.states = Collections.unmodifiableMap(new EnumMap<>(states));
    this.blocked = blocked;
  }

  /**
   * The order of the steps: with e-mail verification required, SMTP comes before the first account;
   * without it, after recovery.
   *
   * @param verificationRequired whether local accounts need a confirmed address
   * @return every step, in order
   */
  public static List<SetupStep> order(boolean verificationRequired) {
    List<SetupStep> out = new ArrayList<>(List.of(SetupStep.values()));

    if (!verificationRequired) {
      out.remove(SetupStep.SMTP);
      out.add(out.indexOf(SetupStep.RECOVERY) + 1, SetupStep.SMTP);
    }

    return out;
  }

  /**
   * @return where the install stands: setup mode, the cluster step, or finished
   */
  public InstallState installState() {
    return state;
  }

  /**
   * @return why nothing but the status is served, empty when the UI serves
   */
  public Optional<Blocked> blocked() {
    return Optional.ofNullable(blocked);
  }

  /**
   * @return true when setup finished
   */
  public boolean isDone() {
    return state == InstallState.DONE;
  }

  /**
   * @return every step, in this install's order
   */
  public List<SetupStep> steps() {
    return order;
  }

  /**
   * The state of one step.
   *
   * @param step the step
   * @return its state
   */
  public StepState state(SetupStep step) {
    return states.get(step);
  }

  /**
   * A step's place in this install's order.
   *
   * @param step the step
   * @return 1 for the first
   */
  public int position(SetupStep step) {
    return order.indexOf(step) + 1;
  }

  /**
   * The steps before one, in order.
   *
   * @param step the step
   * @return those before it
   */
  public List<SetupStep> before(SetupStep step) {
    return order.subList(0, order.indexOf(step));
  }

  /**
   * @return the first step still to do, empty when none
   */
  public Optional<SetupStep> next() {
    for (SetupStep s : order) {
      if (states.get(s) == StepState.TODO) {
        return Optional.of(s);
      }
    }

    return Optional.empty();
  }

  @Override
  public String toString() {
    StringBuilder out = new StringBuilder("SetupStatus{state=").append(state);

    for (SetupStep s : order) {
      out.append(", ").append(s.id()).append('=').append(states.get(s));
    }

    return out.append('}').toString();
  }
}
