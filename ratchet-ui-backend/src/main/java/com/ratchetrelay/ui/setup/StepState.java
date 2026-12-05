package com.ratchetrelay.ui.setup;

/** How far a step is. */
public enum StepState {
    /** Still to do. */
    TODO,
    /** Done in the wizard. */
    DONE,
    /** Set by a property or environment variable; the wizard does not change it. */
    PRESET
}
