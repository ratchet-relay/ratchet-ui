package com.ratchetrelay.ui.dto.setup;

import com.ratchetrelay.ui.model.setup.SetupStatus;
import com.ratchetrelay.ui.model.setup.SetupStep;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.jspecify.annotations.Nullable;

/**
 * Where setup stands: {@code mode} ({@code setup}: setup mode; {@code cluster}: setup mode ended,
 * the cluster step waits; {@code done}), the steps in this install's order and the id of the next
 * one.
 */
public record SetupResponse(String mode, List<SetupStepResponse> steps, @Nullable String next) {

  public static SetupResponse of(SetupStatus status) {
    List<SetupStepResponse> steps = new ArrayList<>();

    for (SetupStep s : status.steps()) {
      steps.add(
          new SetupStepResponse(
              s.id(), status.position(s), status.state(s).name().toLowerCase(Locale.ROOT)));
    }

    return new SetupResponse(
        status.installState().name().toLowerCase(Locale.ROOT),
        steps,
        status.next().map(SetupStep::id).orElse(null));
  }
}
