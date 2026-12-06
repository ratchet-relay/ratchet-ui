package com.ratchetrelay.ui.dto.auth;

/** Local sign-in input. */
public record LoginRequest(String userName, String password) {

    @Override
    public String toString() {
        return "LoginRequest{userName=" + userName + ", password=(hidden)}";
    }
}
