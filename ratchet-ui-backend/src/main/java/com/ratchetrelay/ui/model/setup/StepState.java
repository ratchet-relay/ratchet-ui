package com.ratchetrelay.ui.model.setup;

/** How far a step is. */
public enum StepState {
    /** Still to do. */
    TODO,
    /** Done: in the wizard, or by a property giving a default the wizard may change. */
    DONE,
    /** Set by a property or environment variable; the wizard does not change it. */
    PRESET
}
