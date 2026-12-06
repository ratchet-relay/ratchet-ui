package com.ratchetrelay.ui.security;

import com.nimbusds.jose.util.DefaultResourceRetriever;
import com.nimbusds.jose.util.ResourceRetriever;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.http.converter.FormHttpMessageConverter;
import org.springframework.security.oauth2.client.endpoint.OAuth2AccessTokenResponseClient;
import org.springframework.security.oauth2.client.endpoint.OAuth2AuthorizationCodeGrantRequest;
import org.springframework.security.oauth2.client.endpoint.RestClientAuthorizationCodeTokenResponseClient;
import org.springframework.security.oauth2.client.http.OAuth2ErrorResponseErrorHandler;
import org.springframework.security.oauth2.core.http.converter.OAuth2AccessTokenResponseHttpMessageConverter;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestOperations;
import org.springframework.web.client.RestTemplate;

/**
 * HTTP to OIDC providers through Spring Security's clients (the token request, the user info
 * endpoint, the JWKS): 5 s to connect, 10 s to read, at most 1 MiB; no redirects for the token
 * request and user info. The same limits as the discovery read and the GitHub API client, so a hung
 * provider cannot hold a request thread. Spring's defaults set none.
 */
public final class ProviderHttp {

    /** Time to connect. */
    static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);

    /** Time to read the answer. */
    static final Duration READ_TIMEOUT = Duration.ofSeconds(10);

    /** The largest answer read. */
    static final long MAX_BYTES = 1024 * 1024;

    private static final OAuth2ErrorResponseErrorHandler ERRORS =
            new OAuth2ErrorResponseErrorHandler();

    private ProviderHttp() {}

    /**
     * @return the authorization code exchange, with Spring's converters and error handling
     */
    public static OAuth2AccessTokenResponseClient<OAuth2AuthorizationCodeGrantRequest>
            tokenClient() {
        RestClientAuthorizationCodeTokenResponseClient client =
                new RestClientAuthorizationCodeTokenResponseClient();
        client.setRestClient(
                RestClient.builder()
                        .requestFactory(requestFactory())
                        .requestInterceptor(limited())
                        .configureMessageConverters(c ->
                                c.addCustomConverter(new FormHttpMessageConverter())
                                        .addCustomConverter(
                                                new OAuth2AccessTokenResponseHttpMessageConverter()))
                        .defaultStatusHandler(
                                HttpStatusCode::isError,
                                (request, response) ->
                                        ERRORS.handleError(
                                                request.getURI(), request.getMethod(), response))
                        .build());
        return client;
    }

    /**
     * The user info endpoint's client, with Spring's OAuth2 error handling. Spring's user service
     * takes only a {@code RestOperations}, and {@code RestTemplate} is marked for removal in Spring
     * Framework 7.1: to replace when Spring Security takes a {@code RestClient} there.
     *
     * @return the client
     */
    @SuppressWarnings("removal")
    static RestOperations userInfo() {
        RestTemplate rest = new RestTemplate(requestFactory());
        rest.getInterceptors().add(limited());
        rest.setErrorHandler(ERRORS);
        return rest;
    }

    /**
     * Reads JWKS documents: Nimbus's own retriever, which has the same limits built in.
     *
     * @return the retriever
     */
    static ResourceRetriever jwks() {
        return new DefaultResourceRetriever(
                (int) CONNECT_TIMEOUT.toMillis(), (int) READ_TIMEOUT.toMillis(), (int) MAX_BYTES);
    }

    private static JdkClientHttpRequestFactory requestFactory() {
        HttpClient http =
                HttpClient.newBuilder()
                        .connectTimeout(CONNECT_TIMEOUT)
                        .followRedirects(HttpClient.Redirect.NEVER)
                        .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(READ_TIMEOUT);
        return factory;
    }

    private static ClientHttpRequestInterceptor limited() {
        return (request, body, execution) -> new LimitedResponse(execution.execute(request, body));
    }

    /** An answer whose body stops with an error past {@link #MAX_BYTES}. */
    private static final class LimitedResponse implements ClientHttpResponse {

        private final ClientHttpResponse delegate;

        private LimitedResponse(ClientHttpResponse delegate) {
            this.delegate = delegate;
        }

        @Override
        public HttpStatusCode getStatusCode() throws IOException {
            return delegate.getStatusCode();
        }

        @Override
        public String getStatusText() throws IOException {
            return delegate.getStatusText();
        }

        @Override
        public HttpHeaders getHeaders() {
            return delegate.getHeaders();
        }

        @Override
        public InputStream getBody() throws IOException {
            return new LimitedStream(delegate.getBody());
        }

        @Override
        public void close() {
            delegate.close();
        }
    }

    private static final class LimitedStream extends FilterInputStream {

        private long read;

        private LimitedStream(InputStream in) {
            super(in);
        }

        @Override
        public int read() throws IOException {
            int b = super.read();

            if (b >= 0) {
                count(1);
            }

            return b;
        }

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            int n = super.read(buffer, offset, length);

            if (n > 0) {
                count(n);
            }

            return n;
        }

        private void count(long n) throws IOException {
            read += n;

            if (read > MAX_BYTES) {
                throw new IOException(
                        "the provider's answer is larger than " + MAX_BYTES + " bytes");
            }
        }
    }
}
