package com.ratchetrelay.ui.dto.setup;

import com.ratchetrelay.ui.model.setup.DatabaseStep;
import org.jspecify.annotations.Nullable;

/** The database step: the three variables, and the database ({@code server}) once open. */
public record DatabaseStepResponse(
    VariableResponse url,
    VariableResponse username,
    VariableResponse password,
    @Nullable DatabaseServerResponse server) {

  public static DatabaseStepResponse of(DatabaseStep step) {
    return new DatabaseStepResponse(
        VariableResponse.of(step.url()),
        VariableResponse.of(step.username()),
        VariableResponse.of(step.password()),
        step.server().map(DatabaseServerResponse::of).orElse(null));
  }
}
