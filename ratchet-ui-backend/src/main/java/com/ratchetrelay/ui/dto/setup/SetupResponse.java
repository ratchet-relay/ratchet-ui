package com.ratchetrelay.ui.dto.setup;

import com.ratchetrelay.ui.model.setup.SetupStatus;
import com.ratchetrelay.ui.model.setup.SetupStep;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Where setup stands: the steps in this install's order and the id of the next one. */
public record SetupResponse(String mode, List<SetupStepResponse> steps, String next) {

    public static SetupResponse of(SetupStatus status) {
        List<SetupStepResponse> steps = new ArrayList<>();

        for (SetupStep s : status.steps()) {
            steps.add(
                    new SetupStepResponse(
                            s.id(),
                            status.position(s),
                            status.state(s).name().toLowerCase(Locale.ROOT)));
        }

        return new SetupResponse(
                status.isDone() ? "done" : "setup",
                steps,
                status.next().map(SetupStep::id).orElse(null));
    }
}
