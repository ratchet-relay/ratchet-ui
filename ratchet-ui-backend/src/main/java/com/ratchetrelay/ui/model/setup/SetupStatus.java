package com.ratchetrelay.ui.model.setup;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;

/** Where setup stands: each step's state, and the next step to do. */
public final class SetupStatus {

    private final boolean done;
    private final Map<SetupStep, StepState> steps;

    public SetupStatus(boolean done, Map<SetupStep, StepState> steps) {
        this.done = done;
        this.steps = Collections.unmodifiableMap(new EnumMap<>(steps));
    }

    /**
     * @return true when setup finished
     */
    public boolean isDone() {
        return done;
    }

    /**
     * @return every step and its state, in wizard order
     */
    public Map<SetupStep, StepState> steps() {
        return steps;
    }

    /**
     * The state of one step.
     *
     * @param step the step
     * @return its state
     */
    public StepState state(SetupStep step) {
        return steps.get(step);
    }

    /**
     * @return the first step still to do, empty when none
     */
    public Optional<SetupStep> next() {
        for (Map.Entry<SetupStep, StepState> e : steps.entrySet()) {
            if (e.getValue() == StepState.TODO) {
                return Optional.of(e.getKey());
            }
        }

        return Optional.empty();
    }

    @Override
    public String toString() {
        return "SetupStatus{done=" + done + ", steps=" + steps + "}";
    }
}
