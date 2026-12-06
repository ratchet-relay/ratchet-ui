package com.ratchetrelay.ui.security;

import com.ratchetrelay.ui.service.SetupService;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.Charset;
import org.apache.tomcat.util.http.CookieProcessor;
import org.apache.tomcat.util.http.MimeHeaders;
import org.apache.tomcat.util.http.ServerCookies;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.ResponseCookie;

/**
 * Whether cookies must carry {@code Secure}: yes whenever the public URL is https, whatever the
 * request looks like. Behind a proxy that ends TLS the app sees plain HTTP, and Tomcat and Spring
 * would leave the flag off. Read on each cookie, since the wizard sets the public URL while the app
 * runs. Before the public URL is known (setup steps 1 and 2), the request decides, as by default.
 */
public final class SecureCookies {

    private final ObjectProvider<SetupService> setup;

    /**
     * @param setup the setup service (the public URL); looked up on use, as the web server is made
     *     first
     */
    public SecureCookies(ObjectProvider<SetupService> setup) {
        this.setup = setup;
    }

    /**
     * @return true when the public URL is https
     */
    public boolean required() {
        SetupService s = setup.getIfAvailable();
        return s != null && s.publicUrl().map(u -> u.value().startsWith("https://")).orElse(false);
    }

    /**
     * For Spring Security's CSRF cookie.
     *
     * @param cookie the cookie being made
     */
    public void customize(ResponseCookie.ResponseCookieBuilder cookie) {
        if (required()) {
            cookie.secure(true);
        }
    }

    /**
     * Wraps Tomcat's cookie processor (the session cookie and any cookie added through the servlet
     * API), keeping what it does (SameSite included) and adding {@code Secure} when {@link
     * #required()}.
     *
     * @param delegate the processor in place
     * @return the wrapping processor
     */
    public CookieProcessor wrap(CookieProcessor delegate) {
        return new CookieProcessor() {
            @Override
            public void parseCookieHeader(MimeHeaders headers, ServerCookies serverCookies) {
                delegate.parseCookieHeader(headers, serverCookies);
            }

            @Override
            public String generateHeader(Cookie cookie, HttpServletRequest request) {
                if (required()) {
                    cookie.setSecure(true);
                }

                return delegate.generateHeader(cookie, request);
            }

            @Override
            public Charset getCharset() {
                return delegate.getCharset();
            }
        };
    }
}
