package com.ratchetrelay.ui.model.setup;

/** How the app is reached over HTTPS: the TLS step's choice. */
public enum TlsChoice {

  /** This app serves HTTPS from a certificate and key the variables hold. */
  HTTPS,
  /** HTTPS ends before this app (a proxy or load balancer), or nowhere: it serves HTTP. */
  HTTP
}
