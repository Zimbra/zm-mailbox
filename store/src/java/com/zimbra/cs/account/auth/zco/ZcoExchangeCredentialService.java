/*
 * ***** BEGIN LICENSE BLOCK *****
 * Zimbra Collaboration Suite Server
 * Copyright (C) 2026 Synacor, Inc.
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software Foundation,
 * version 2 of the License.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY;
 * without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU General Public License for more details.
 * You should have received a copy of the GNU General Public License along with this program.
 * If not, see <https://www.gnu.org/licenses/>.
 * ***** END LICENSE BLOCK *****
 */
package com.zimbra.cs.account.auth.zco;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.function.Supplier;
import java.util.regex.Pattern;

import com.zimbra.common.account.Key;
import com.zimbra.common.service.ServiceException;
import com.zimbra.common.util.ZimbraLog;
import com.zimbra.cs.account.Account;
import com.zimbra.cs.account.AccountServiceException.AuthFailedServiceException;
import com.zimbra.cs.account.Domain;
import com.zimbra.cs.account.Provisioning;
import com.zimbra.cs.memcached.MemcachedConnector;

/**
 * Issues and redeems the short-lived, single-use credential that the SAML login hands to a native client's
 * loopback listener (Zimbra Connector for Outlook or Zimbra Desktop), and keeps the AuthnRequest correlation
 * record that lets the SAML receiver check InResponseTo for those logins.
 *
 * The SAML extension calls recordAuthnRequest, consumeAuthnRequest and issueCredential.
 * ExchangeAuthRequest calls redeem.
 *
 * Every credential is issued for one audience, and can only be redeemed by a caller presenting that audience,
 * so a ZCO credential is never redeemable as a Desktop credential or the other way round.
 */
public final class ZcoExchangeCredentialService {

    /** Version prefix. It also tells the server this value is not an AuthToken. */
    public static final String CREDENTIAL_PREFIX = "zcx1.";
    /** Audience of a credential issued for the Zimbra Connector for Outlook. The account must be named on redeem. */
    public static final String AUDIENCE_ZCO = "zco";
    /** Audience of a credential issued for Zimbra Desktop. The account may be omitted on redeem. */
    public static final String AUDIENCE_DESKTOP = "zd";
    /** The LLD fixes 5 minutes. The design recommends 60 to 120 seconds once measured. */
    public static final long CREDENTIAL_LIFETIME_MS = 5 * 60 * 1000L;
    /** Long enough to cover IdP login and MFA. */
    public static final long AUTHN_REQUEST_LIFETIME_MS = 10 * 60 * 1000L;

    private static final String CREDENTIAL_KEY_PREFIX = "cred:";
    private static final String AUTHN_KEY_PREFIX = "authn:";
    private static final String RECORD_VERSION = "v1";

    private static final Pattern HANDLE = Pattern.compile("^zcx1\\.[A-Za-z0-9_-]{43}$");
    private static final Pattern B64URL_43 = Pattern.compile("^[A-Za-z0-9_-]{43}$");
    private static final Pattern NONCE = Pattern.compile("^[A-Za-z0-9_-]{16}$");
    private static final Pattern SAML_ID = Pattern.compile("^[A-Za-z0-9_.:-]{1,256}$");

    private static final ZcoExchangeCredentialService INSTANCE =
            new ZcoExchangeCredentialService(new DefaultStoreProvider());

    private final SecureRandom random = new SecureRandom();
    private final Supplier<ZcoCredentialStore> storeProvider;

    ZcoExchangeCredentialService(Supplier<ZcoCredentialStore> storeProvider) {
        this.storeProvider = storeProvider;
    }

    public static ZcoExchangeCredentialService getInstance() {
        return INSTANCE;
    }

    // ---- AuthnRequest correlation record (written at /samllogin, consumed at /samlreceiver) ----

    /** Records the AuthnRequest ID against the RelayState nonce. Throws when the store cannot take it. */
    public void recordAuthnRequest(String nonce, String authnRequestId) throws ServiceException {
        if (nonce == null || !NONCE.matcher(nonce).matches()
                || authnRequestId == null || !SAML_ID.matcher(authnRequestId).matches()) {
            throw ServiceException.INVALID_REQUEST("invalid ZCO AuthnRequest record", null);
        }
        if (!storeProvider.get().put(AUTHN_KEY_PREFIX + nonce, authnRequestId, AUTHN_REQUEST_LIFETIME_MS)) {
            throw ServiceException.FAILURE("ZCO exchange store unavailable", null);
        }
    }

    /**
     * Checks that the response's InResponseTo equals the AuthnRequest ID recorded for the nonce, and
     * consumes the record. Returns false for a missing, unknown, mismatched or already used record.
     */
    public boolean consumeAuthnRequest(String nonce, String inResponseTo) {
        if (nonce == null || !NONCE.matcher(nonce).matches() || inResponseTo == null || inResponseTo.isEmpty()) {
            return false;
        }
        final ZcoCredentialStore store = storeProvider.get();
        final String key = AUTHN_KEY_PREFIX + nonce;
        final String recorded = store.get(key);
        if (recorded == null || !constantTimeEquals(recorded, inResponseTo)) {
            return false;
        }
        return store.delete(key);   // only the delete winner proceeds, so a replay fails
    }

    // ---- exchange credential ----

    /**
     * Issues the credential for the loopback form. The raw handle is returned once and never stored.
     *
     * @param account the account the credential is issued for
     * @param challenge base64url(SHA-256(verifier)), 43 characters
     * @param audience {@link #AUDIENCE_ZCO} or {@link #AUDIENCE_DESKTOP}. The credential can only be redeemed
     *        with the same audience.
     * @throws ServiceException INVALID_REQUEST when the account, challenge or audience is invalid
     */
    public String issueCredential(Account account, String challenge, String audience) throws ServiceException {
        if (account == null || challenge == null || !B64URL_43.matcher(challenge).matches()) {
            throw ServiceException.INVALID_REQUEST("invalid ZCO challenge", null);
        }
        if (!isKnownAudience(audience)) {
            throw ServiceException.INVALID_REQUEST("invalid ZCO credential audience", null);
        }
        final byte[] raw = new byte[32];   // 256 bits
        random.nextBytes(raw);
        final String handle = CREDENTIAL_PREFIX + b64url(raw);

        final long expiresAt = System.currentTimeMillis() + CREDENTIAL_LIFETIME_MS;
        final String record = String.join("|", RECORD_VERSION, account.getId(), challenge, audience,
                Long.toString(expiresAt));
        if (!storeProvider.get().put(CREDENTIAL_KEY_PREFIX + sha256Hex(handle), record, CREDENTIAL_LIFETIME_MS)) {
            throw ServiceException.FAILURE("ZCO exchange store unavailable", null);
        }
        return handle;
    }

    /**
     * Redeems a credential. Every failure throws the same authentication failure, and the reason goes to the
     * security log only. The credential, verifier and challenge are never logged.
     *
     * @param handle the credential
     * @param verifier the PKCE-style verifier whose hash was the challenge at issue time
     * @param requested the account the client says it is signing in to, resolved by the caller. Required for
     *        {@link #AUDIENCE_ZCO}. Optional for {@link #AUDIENCE_DESKTOP}: when null the account check is
     *        skipped, when non-null it must be the account the credential was issued for.
     * @param audience the audience the caller redeems as. It must equal the audience the credential was issued for.
     * @return the account the credential was issued for
     */
    public Account redeem(String handle, String verifier, Account requested, String audience)
            throws ServiceException {
        if (handle == null || !HANDLE.matcher(handle).matches()
                || verifier == null || !B64URL_43.matcher(verifier).matches()) {
            throw rejected("malformed", null);
        }
        if (!isKnownAudience(audience)) {
            throw rejected("unknown-audience", null);
        }
        final ZcoCredentialStore store = storeProvider.get();
        final String key = CREDENTIAL_KEY_PREFIX + sha256Hex(handle);

        final String[] rec = parse(store.get(key));
        if (rec == null) {
            throw rejected("unknown-or-expired", key);
        }
        final String accountId = rec[1];
        final String challenge = rec[2];
        if (!audience.equals(rec[3])) {
            store.delete(key);   // burn: a credential presented as the wrong kind of client is spent
            throw rejected("audience-mismatch", key);
        }
        if (System.currentTimeMillis() > Long.parseLong(rec[4])) {
            store.delete(key);
            throw rejected("expired", key);
        }
        // Proof of possession: SHA-256(V) must equal the challenge stored at issue time.
        final String computed = b64url(sha256(verifier.getBytes(StandardCharsets.US_ASCII)));
        if (!constantTimeEquals(computed, challenge)) {
            store.delete(key);   // burn on a wrong verifier
            throw rejected("verifier-mismatch", key);
        }
        // Account binding. ZCO must name the account it is signing in to. Desktop may leave it out, but an account
        // it does name must still be the one the credential was issued for.
        if (requested == null) {
            if (AUDIENCE_ZCO.equals(audience)) {
                store.delete(key);   // burn
                throw rejected("account-missing", key);
            }
        } else if (!accountId.equalsIgnoreCase(requested.getId())) {
            store.delete(key);   // burn
            throw rejected("account-mismatch", key);
        }
        if (!store.delete(key)) {   // atomic consume: only the winner continues
            throw rejected("lost-race", key);
        }

        // Re-check the account after the consume.
        final Account account = Provisioning.getInstance().get(Key.AccountBy.id, accountId);
        if (account == null || !account.isAccountStatusActive()) {
            throw rejected("account-not-active", key);
        }
        if (!browserAuthConfigured(account)) {
            throw rejected("browser-auth-not-configured", key);
        }
        return account;
    }

    private static boolean isKnownAudience(String audience) {
        return AUDIENCE_ZCO.equals(audience) || AUDIENCE_DESKTOP.equals(audience);
    }

    /** Browser auth must still be configured for the domain: login URL and SAML SSO endpoint are both set. */
    private static boolean browserAuthConfigured(Account account) throws ServiceException {
        final Domain domain = Provisioning.getInstance().getDomain(account);
        if (domain == null) {
            return false;
        }
        final String loginUrl = domain.getWebClientLoginURL();
        final String[] ssoUrl = domain.getSamlSSOURL();
        return loginUrl != null && !loginUrl.isEmpty() && ssoUrl != null && ssoUrl.length > 0;
    }

    /** Returns [version, accountId, challenge, audience, expiresAt], or null when absent or malformed. */
    private static String[] parse(String record) {
        if (record == null) {
            return null;
        }
        final String[] f = record.split("\\|", -1);
        if (f.length != 5 || !RECORD_VERSION.equals(f[0])) {
            return null;
        }
        try {
            Long.parseLong(f[4]);
        } catch (NumberFormatException e) {
            return null;
        }
        return f;
    }

    private static AuthFailedServiceException rejected(String reason, String key) {
        // The reason and the first 8 characters of the record key go to the log only.
        ZimbraLog.security.warn("ZCO exchange rejected: reason=%s key=%s", reason,
                key == null ? "-" : key.substring(key.indexOf(':') + 1, key.indexOf(':') + 9));
        return AuthFailedServiceException.AUTH_FAILED("ZCO exchange failed");
    }

    private static boolean constantTimeEquals(String a, String b) {
        return MessageDigest.isEqual(a.getBytes(StandardCharsets.US_ASCII), b.getBytes(StandardCharsets.US_ASCII));
    }

    private static byte[] sha256(byte[] in) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(in);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);   // SHA-256 is required on every JRE
        }
    }

    private static String sha256Hex(String s) {
        final StringBuilder sb = new StringBuilder();
        for (byte b : sha256(s.getBytes(StandardCharsets.US_ASCII))) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }

    private static String b64url(byte[] b) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    /** Memcached when it is connected, otherwise a single-node in-memory store. */
    private static final class DefaultStoreProvider implements Supplier<ZcoCredentialStore> {
        private final ZcoCredentialStore memcached = new MemcachedZcoCredentialStore();
        private final ZcoCredentialStore inMemory = new InMemoryZcoCredentialStore();
        private volatile boolean warned;

        @Override
        public ZcoCredentialStore get() {
            if (MemcachedConnector.isConnected()) {
                return memcached;
            }
            if (!warned) {
                warned = true;
                ZimbraLog.security.warn("ZCO exchange: memcached is not connected, using the in-memory store. "
                        + "Single use is only guaranteed on a single node.");
            }
            return inMemory;
        }
    }
}
