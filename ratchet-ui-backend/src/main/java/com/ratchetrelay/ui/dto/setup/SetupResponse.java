package com.ratchetrelay.ui.dto.setup;

import com.ratchetrelay.ui.model.setup.SetupStatus;
import com.ratchetrelay.ui.model.setup.SetupStep;
import com.ratchetrelay.ui.model.setup.StepState;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Where setup stands. */
public record SetupResponse(String mode, List<SetupStepResponse> steps, String next) {

    public static SetupResponse of(SetupStatus status) {
        List<SetupStepResponse> steps = new ArrayList<>();

        for (Map.Entry<SetupStep, StepState> e : status.steps().entrySet()) {
            steps.add(
                    new SetupStepResponse(
                            e.getKey().number(),
                            e.getKey().name(),
                            e.getValue().name().toLowerCase(Locale.ROOT)));
        }

        return new SetupResponse(
                status.isDone() ? "done" : "setup",
                steps,
                status.next().map(Enum::name).orElse(null));
    }
}
