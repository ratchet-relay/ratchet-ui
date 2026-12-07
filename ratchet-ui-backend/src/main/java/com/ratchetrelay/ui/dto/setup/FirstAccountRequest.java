package com.ratchetrelay.ui.dto.setup;

/**
 * The first account step's input: a local account; {@code name} is the name shown, the user name
 * when left out; {@code email} needed while mail is on (a confirmation link goes to it), refused
 * while it is off.
 */
public record FirstAccountRequest(String userName, String password, String name, String email) {

    @Override
    public String toString() {
        return "FirstAccountRequest{userName=" + userName + ", password=(hidden)}";
    }
}
