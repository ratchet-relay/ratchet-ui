package com.ratchetrelay.ui.security.impl;

import com.ratchetrelay.ui.exception.PasskeyException;
import com.ratchetrelay.ui.model.setup.PublicUrl;
import com.ratchetrelay.ui.model.unlock.Passkey;
import com.ratchetrelay.ui.model.unlock.PasskeyState;
import com.ratchetrelay.ui.repository.SettingRepository;
import com.ratchetrelay.ui.repository.UnlockMethodRepository;
import com.ratchetrelay.ui.security.PasskeyCeremony;
import com.ratchetrelay.ui.security.PasskeyRelyingParty;
import com.ratchetrelay.ui.service.SetupService;
import java.net.URI;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.web.webauthn.api.AttestationConveyancePreference;
import org.springframework.security.web.webauthn.api.AuthenticationExtensionsClientInputs;
import org.springframework.security.web.webauthn.api.AuthenticatorAssertionResponse;
import org.springframework.security.web.webauthn.api.AuthenticatorAttestationResponse;
import org.springframework.security.web.webauthn.api.AuthenticatorSelectionCriteria;
import org.springframework.security.web.webauthn.api.AuthenticatorTransport;
import org.springframework.security.web.webauthn.api.Bytes;
import org.springframework.security.web.webauthn.api.CredentialRecord;
import org.springframework.security.web.webauthn.api.ImmutableAuthenticationExtensionsClientInput;
import org.springframework.security.web.webauthn.api.ImmutableAuthenticationExtensionsClientInputs;
import org.springframework.security.web.webauthn.api.ImmutableCredentialRecord;
import org.springframework.security.web.webauthn.api.ImmutablePublicKeyCose;
import org.springframework.security.web.webauthn.api.ImmutablePublicKeyCredentialUserEntity;
import org.springframework.security.web.webauthn.api.PublicKeyCredential;
import org.springframework.security.web.webauthn.api.PublicKeyCredentialCreationOptions;
import org.springframework.security.web.webauthn.api.PublicKeyCredentialDescriptor;
import org.springframework.security.web.webauthn.api.PublicKeyCredentialParameters;
import org.springframework.security.web.webauthn.api.PublicKeyCredentialRequestOptions;
import org.springframework.security.web.webauthn.api.PublicKeyCredentialRpEntity;
import org.springframework.security.web.webauthn.api.PublicKeyCredentialType;
import org.springframework.security.web.webauthn.api.PublicKeyCredentialUserEntity;
import org.springframework.security.web.webauthn.api.ResidentKeyRequirement;
import org.springframework.security.web.webauthn.api.UserVerificationRequirement;
import org.springframework.security.web.webauthn.jackson.WebauthnJacksonModule;
import org.springframework.security.web.webauthn.management.ImmutableRelyingPartyRegistrationRequest;
import org.springframework.security.web.webauthn.management.PublicKeyCredentialUserEntityRepository;
import org.springframework.security.web.webauthn.management.RelyingPartyAuthenticationRequest;
import org.springframework.security.web.webauthn.management.RelyingPartyPublicKey;
import org.springframework.security.web.webauthn.management.UserCredentialRepository;
import org.springframework.security.web.webauthn.management.Webauthn4JRelyingPartyOperations;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * The {@link PasskeyRelyingParty} over Spring Security's {@link Webauthn4JRelyingPartyOperations},
 * used for its checks only: the options are built here (user verification required, the PRF
 * extension), and Spring's credential and user repositories are adapters over {@link
 * UnlockMethodRepository}. A new passkey is stored pending by the adapter when Spring saves it.
 */
public final class PasskeyRelyingPartyImpl implements PasskeyRelyingParty {

    /** The setting that holds the install's PRF salt (base64url, 32 random bytes; not secret). */
    public static final String PRF_SALT = "passkey.prf-salt";

    private static final Logger LOG = LoggerFactory.getLogger(PasskeyRelyingPartyImpl.class);
    private static final Duration TIMEOUT = Duration.ofMinutes(5);
    private static final String RP_NAME = "Ratchet UI";

    private final SetupService setup;
    private final UnlockMethodRepository methods;
    private final SettingRepository settings;
    private final Clock clock;
    private final SecureRandom random;
    private final JsonMapper json =
            JsonMapper.builder().addModule(new WebauthnJacksonModule()).build();
    private final Map<String, Webauthn4JRelyingPartyOperations> operations =
            new ConcurrentHashMap<>();
    private final Credentials credentials = new Credentials();
    private final UserEntities userEntities = new UserEntities();
    private final Object saltLock = new Object();

    /**
     * @param setup the public URL
     * @param methods the stored passkeys
     * @param settings the PRF salt
     * @param clock the clock
     * @param random the source of handles and salts
     */
    public PasskeyRelyingPartyImpl(
            SetupService setup,
            UnlockMethodRepository methods,
            SettingRepository settings,
            Clock clock,
            SecureRandom random) {
        this.setup = setup;
        this.methods = methods;
        this.settings = settings;
        this.clock = clock;
        this.random = random;
    }

    @Override
    public PasskeyCeremony creation(
            long userId, String name, String displayName, List<Passkey> existing, String label) {
        String handle =
                methods.passkeyHandle(userId)
                        .orElseGet(() -> {
                            byte[] h = new byte[32];
                            random.nextBytes(h);
                            methods.setPasskeyHandle(userId, new Bytes(h).toBase64UrlString());
                            return methods.passkeyHandle(userId).orElseThrow();
                        });
        PublicKeyCredentialUserEntity user =
                ImmutablePublicKeyCredentialUserEntity.builder()
                        .id(Bytes.fromBase64(handle))
                        .name(name)
                        .displayName(displayName)
                        .build();
        PublicKeyCredentialCreationOptions options =
                PublicKeyCredentialCreationOptions.builder()
                        .attestation(AttestationConveyancePreference.NONE)
                        .pubKeyCredParams(
                                PublicKeyCredentialParameters.EdDSA,
                                PublicKeyCredentialParameters.ES256,
                                PublicKeyCredentialParameters.RS256)
                        .authenticatorSelection(
                                AuthenticatorSelectionCriteria.builder()
                                        .userVerification(UserVerificationRequirement.REQUIRED)
                                        .residentKey(ResidentKeyRequirement.REQUIRED)
                                        .build())
                        .challenge(Bytes.random())
                        .extensions(
                                new ImmutableAuthenticationExtensionsClientInputs(
                                        ImmutableAuthenticationExtensionsClientInput.credProps,
                                        new ImmutableAuthenticationExtensionsClientInput<
                                                Map<String, Object>>("prf", Map.of())))
                        .timeout(TIMEOUT)
                        .user(user)
                        .rp(PublicKeyCredentialRpEntity.builder().id(rpId()).name(RP_NAME).build())
                        .excludeCredentials(descriptors(existing))
                        .build();
        return new PasskeyCeremony(
                PasskeyCeremony.Kind.CREATE,
                json.writeValueAsString(options),
                options,
                label,
                null);
    }

    @Override
    public PasskeyCeremony request(PasskeyCeremony.Kind kind, List<Passkey> allow, Long passkeyId) {
        if (kind == PasskeyCeremony.Kind.CREATE) {
            throw new IllegalArgumentException("a request ceremony is not CREATE");
        }

        String salt = Base64.getUrlEncoder().withoutPadding().encodeToString(prfSalt());
        AuthenticationExtensionsClientInputs extensions =
                new ImmutableAuthenticationExtensionsClientInputs(
                        new ImmutableAuthenticationExtensionsClientInput<Map<String, Object>>(
                                "prf", Map.of("eval", Map.of("first", salt))));
        PublicKeyCredentialRequestOptions options =
                PublicKeyCredentialRequestOptions.builder()
                        .allowCredentials(descriptors(allow))
                        .challenge(Bytes.random())
                        .rpId(rpId())
                        .timeout(TIMEOUT)
                        .userVerification(UserVerificationRequirement.REQUIRED)
                        .extensions(extensions)
                        .build();
        return new PasskeyCeremony(
                kind, json.writeValueAsString(options), options, null, passkeyId);
    }

    @Override
    public Passkey register(PasskeyCeremony creation, JsonNode credential) {
        if (creation.kind() != PasskeyCeremony.Kind.CREATE) {
            throw new IllegalArgumentException("not a CREATE ceremony");
        }

        PublicKeyCredentialCreationOptions options =
                (PublicKeyCredentialCreationOptions) creation.options();
        PublicKeyCredential<AuthenticatorAttestationResponse> pkc =
                read(credential, AuthenticatorAttestationResponse.class);
        String label = creation.label().orElse("Passkey");

        try {
            ops().registerCredential(
                            new ImmutableRelyingPartyRegistrationRequest(
                                    options, new RelyingPartyPublicKey(pkc, label)));
        } catch (RuntimeException e) {
            throw refused("registration", e);
        }

        return methods.passkeyByCredential(pkc.getRawId().toBase64UrlString())
                .orElseThrow(() -> new PasskeyException("the passkey was not stored"));
    }

    @Override
    public Passkey verify(PasskeyCeremony request, JsonNode credential) {
        if (request.kind() == PasskeyCeremony.Kind.CREATE) {
            throw new IllegalArgumentException("not a request ceremony");
        }

        PublicKeyCredentialRequestOptions options =
                (PublicKeyCredentialRequestOptions) request.options();
        PublicKeyCredential<AuthenticatorAssertionResponse> pkc =
                read(credential, AuthenticatorAssertionResponse.class);
        String credentialId = pkc.getRawId().toBase64UrlString();
        Optional<Passkey> known = methods.passkeyByCredential(credentialId);

        if (known.isEmpty()) {
            throw new PasskeyException("unknown passkey");
        }

        Bytes userHandle = pkc.getResponse().getUserHandle();

        if (userHandle != null) {
            Optional<Long> owner = methods.userByPasskeyHandle(userHandle.toBase64UrlString());

            if (owner.isEmpty() || owner.get() != known.get().userId()) {
                throw new PasskeyException("the passkey's user handle is not its user's");
            }
        }

        try {
            ops().authenticate(new RelyingPartyAuthenticationRequest(options, pkc));
        } catch (RuntimeException e) {
            throw refused("assertion", e);
        }

        return methods.passkeyByCredential(credentialId).orElseThrow();
    }

    @Override
    public byte[] prfSalt() {
        Optional<String> stored = settings.get(PRF_SALT);

        if (stored.isEmpty()) {
            synchronized (saltLock) {
                stored = settings.get(PRF_SALT);

                if (stored.isEmpty()) {
                    byte[] salt = new byte[32];
                    random.nextBytes(salt);
                    settings.put(
                            PRF_SALT, Base64.getUrlEncoder().withoutPadding().encodeToString(salt));
                    stored = settings.get(PRF_SALT);
                }
            }
        }

        return Base64.getUrlDecoder().decode(stored.orElseThrow());
    }

    private <R extends org.springframework.security.web.webauthn.api.AuthenticatorResponse>
            PublicKeyCredential<R> read(JsonNode credential, Class<R> response) {
        if (!(credential instanceof ObjectNode object)) {
            throw new PasskeyException("credential: a WebAuthn credential (JSON object) is needed");
        }

        ObjectNode copy = object.deepCopy();
        // The PRF output is a secret that travels in its own field: never parsed or kept here.
        JsonNode results = copy.get("clientExtensionResults");

        if (results instanceof ObjectNode r) {
            r.remove("prf");
        }

        JavaType type =
                json.getTypeFactory().constructParametricType(PublicKeyCredential.class, response);

        try {
            return json.treeToValue(copy, type);
        } catch (RuntimeException e) {
            throw new PasskeyException(
                    "credential: not a WebAuthn credential (" + e.getClass().getSimpleName() + ")");
        }
    }

    private PasskeyException refused(String what, RuntimeException e) {
        LOG.debug("Passkey {} refused: {}", what, e.getClass().getName());
        return new PasskeyException(
                "the passkey "
                        + what
                        + " does not check out ("
                        + e.getClass().getSimpleName()
                        + ")");
    }

    private Webauthn4JRelyingPartyOperations ops() {
        String origin = origin();
        return operations.computeIfAbsent(
                origin,
                o -> {
                    operations.clear();
                    return new Webauthn4JRelyingPartyOperations(
                            userEntities,
                            credentials,
                            PublicKeyCredentialRpEntity.builder().id(rpId()).name(RP_NAME).build(),
                            Set.of(o));
                });
    }

    private String origin() {
        return publicUrl().value();
    }

    private String rpId() {
        return URI.create(publicUrl().value()).getHost();
    }

    private PublicUrl publicUrl() {
        return setup.publicUrl()
                .orElseThrow(() -> new PasskeyException("no public URL yet (setup step 2)"));
    }

    private static List<PublicKeyCredentialDescriptor> descriptors(List<Passkey> passkeys) {
        List<PublicKeyCredentialDescriptor> out = new ArrayList<>();

        for (Passkey p : passkeys) {
            Set<AuthenticatorTransport> transports = new HashSet<>();

            for (String t : p.transports()) {
                transports.add(AuthenticatorTransport.valueOf(t));
            }

            out.add(
                    PublicKeyCredentialDescriptor.builder()
                            .type(PublicKeyCredentialType.PUBLIC_KEY)
                            .id(Bytes.fromBase64(p.credentialId()))
                            .transports(transports)
                            .build());
        }

        return out;
    }

    private static CredentialRecord record(Passkey p, String handle) {
        Set<AuthenticatorTransport> transports = new HashSet<>();

        for (String t : p.transports()) {
            transports.add(AuthenticatorTransport.valueOf(t));
        }

        ImmutableCredentialRecord.ImmutableCredentialRecordBuilder b =
                ImmutableCredentialRecord.builder()
                        .credentialType(PublicKeyCredentialType.PUBLIC_KEY)
                        .credentialId(Bytes.fromBase64(p.credentialId()))
                        .userEntityUserId(Bytes.fromBase64(handle))
                        .publicKey(
                                new ImmutablePublicKeyCose(
                                        Bytes.fromBase64(p.publicKey()).getBytes()))
                        .signatureCount(p.signCount())
                        .uvInitialized(p.uvInitialized())
                        .transports(transports)
                        .backupEligible(p.backupEligible())
                        .backupState(p.backupState())
                        .label(p.label())
                        .created(p.createdAt());
        p.attestationObject().ifPresent(a -> b.attestationObject(Bytes.fromBase64(a)));
        p.clientData().ifPresent(c -> b.attestationClientDataJSON(Bytes.fromBase64(c)));
        p.lastUsedAt().ifPresent(b::lastUsed);
        return b.build();
    }

    /** Spring's credential store over the passkey table. */
    private final class Credentials implements UserCredentialRepository {

        @Override
        public void delete(Bytes credentialId) {
            throw new UnsupportedOperationException("passkeys are deleted by the UI's own calls");
        }

        @Override
        public void save(CredentialRecord record) {
            String credentialId = record.getCredentialId().toBase64UrlString();

            if (methods.passkeyByCredential(credentialId).isPresent()) {
                methods.passkeyUsed(
                        credentialId,
                        record.getSignatureCount(),
                        record.getLastUsed() == null ? clock.instant() : record.getLastUsed());
                return;
            }

            long userId =
                    methods.userByPasskeyHandle(record.getUserEntityUserId().toBase64UrlString())
                            .orElseThrow(
                                    () -> new PasskeyException("no user has this user handle"));
            Set<String> transports = new HashSet<>();

            for (AuthenticatorTransport t : record.getTransports()) {
                transports.add(t.getValue());
            }

            methods.addPasskey(
                    Passkey.builder(
                                    userId,
                                    credentialId,
                                    new Bytes(record.getPublicKey().getBytes()).toBase64UrlString())
                            .signCount(record.getSignatureCount())
                            .uvInitialized(record.isUvInitialized())
                            .backupEligible(record.isBackupEligible())
                            .backupState(record.isBackupState())
                            .transports(transports)
                            .attestationObject(
                                    record.getAttestationObject() == null
                                            ? null
                                            : record.getAttestationObject().toBase64UrlString())
                            .clientData(
                                    record.getAttestationClientDataJSON() == null
                                            ? null
                                            : record.getAttestationClientDataJSON()
                                                    .toBase64UrlString())
                            .label(record.getLabel())
                            .state(PasskeyState.PENDING)
                            .createdAt(clock.instant())
                            .build());
        }

        @Override
        public CredentialRecord findByCredentialId(Bytes credentialId) {
            Optional<Passkey> p = methods.passkeyByCredential(credentialId.toBase64UrlString());

            if (p.isEmpty()) {
                return null;
            }

            String handle = methods.passkeyHandle(p.get().userId()).orElse(null);
            return handle == null ? null : record(p.get(), handle);
        }

        @Override
        public List<CredentialRecord> findByUserId(Bytes userHandle) {
            Optional<Long> user = methods.userByPasskeyHandle(userHandle.toBase64UrlString());
            List<CredentialRecord> out = new ArrayList<>();

            if (user.isPresent()) {
                for (Passkey p : methods.passkeys(user.get())) {
                    out.add(record(p, userHandle.toBase64UrlString()));
                }
            }

            return out;
        }
    }

    /** Spring's user store: users by WebAuthn handle (only {@code findById} is used). */
    private final class UserEntities implements PublicKeyCredentialUserEntityRepository {

        @Override
        public PublicKeyCredentialUserEntity findById(Bytes id) {
            Optional<Long> user = methods.userByPasskeyHandle(id.toBase64UrlString());
            return user.map(u ->
                            ImmutablePublicKeyCredentialUserEntity.builder()
                                    .id(id)
                                    .name("user-" + u)
                                    .displayName("user-" + u)
                                    .build())
                    .orElse(null);
        }

        @Override
        public PublicKeyCredentialUserEntity findByUsername(String username) {
            return null;
        }

        @Override
        public void save(PublicKeyCredentialUserEntity userEntity) {
            throw new UnsupportedOperationException("user handles are made by the UI's own calls");
        }

        @Override
        public void delete(Bytes id) {
            throw new UnsupportedOperationException("user handles are made by the UI's own calls");
        }
    }
}
