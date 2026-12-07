package com.ratchetrelay.ui.controller;

import io.swagger.v3.oas.annotations.responses.ApiResponse;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * The error answers every call to a cluster may give ({@code ClusterErrors}, {@code ConnectErrors},
 * the 423 of a locked session), for the OpenAPI document. An endpoint that calls a cluster carries
 * it and lists only its own answers besides (its 400, 404 and 409 reasons).
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
@ApiResponse(
    responseCode = "403",
    description = "`denied`: the certificate has no right to this (with `rightsChanged`).")
@ApiResponse(
    responseCode = "422",
    description =
        "`tlsRefused`: the cluster refused the certificate; `rejected`: the cluster refused the"
            + " request.")
@ApiResponse(responseCode = "423", description = "`locked`: unlock first (`unlockWith` names how).")
@ApiResponse(responseCode = "502", description = "`connectionFailed` or `serverError`.")
@ApiResponse(
    responseCode = "503",
    description = "`retry`: the cluster is busy or between leaders; retryable.")
@ApiResponse(responseCode = "504", description = "`timeout`: the cluster did not answer in time.")
@interface ClusterCallResponses {}
