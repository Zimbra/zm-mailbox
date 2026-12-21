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
package com.zimbra.cs.service.account;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import org.json.JSONException;

import com.zimbra.common.account.Key.CacheEntryBy;
import com.zimbra.common.service.ServiceException;
import com.zimbra.common.soap.AdminConstants;
import com.zimbra.cs.account.Account;
import com.zimbra.cs.account.Config;
import com.zimbra.cs.account.Provisioning;
import com.zimbra.cs.account.Provisioning.CacheEntry;
import com.zimbra.cs.account.Server;
import com.zimbra.cs.account.ldap.LdapProv;
import com.zimbra.cs.account.ldap.entry.LdapEntry;
import com.zimbra.cs.account.soap.SoapProvisioning;
import com.zimbra.cs.httpclient.URLUtil;
import com.zimbra.cs.ldap.LdapClient;
import com.zimbra.cs.ldap.LdapServerType;
import com.zimbra.cs.ldap.LdapUsage;
import com.zimbra.cs.ldap.ZLdapContext;
import com.zimbra.cs.ldap.ZLdapFilter;
import com.zimbra.cs.ldap.ZLdapFilterFactory;
import com.zimbra.cs.ldap.ZLdapFilterFactory.FilterId;
import com.zimbra.soap.admin.type.CacheEntryType;

/**
 * Internal EULA persistence and patch-publication operations.
 */
public final class EulaService {
    static final String DETAILS = "zimbraEulaDetails";
    static final String ACCEPTANCE = "zimbraEulaAcceptance";
    private static final int MAX_ATTEMPTS = 5;

    private EulaService() {
    }

    static EulaStatus status(Account account) throws ServiceException {
        Provisioning prov = Provisioning.getInstance();
        EulaData document = parseDocument(prov.getConfig().getAttr(DETAILS));
        if (document == null) {
            return new EulaStatus(null, false);
        }
        EulaData receipt = parseAcceptance(account.getAttr(ACCEPTANCE, false));
        return new EulaStatus(document, EulaData.acceptanceRequired(document, receipt));
    }

    static void accept(Account account, long version) throws ServiceException {
        if (version <= 0) {
            throw ServiceException.INVALID_REQUEST("EULA version must be a positive integer", null);
        }
        LdapProv prov = LdapProv.getInst();
        if (!(account instanceof LdapEntry)) {
            throw ServiceException.FAILURE("EULA acceptance requires an LDAP account", null);
        }
        String accountDn = ((LdapEntry) account).getDN();
        ZLdapContext zlc = null;
        try {
            zlc = LdapClient.getContext(LdapServerType.MASTER, LdapUsage.MODIFY_ACCOUNT);
            for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
                requireCurrentVersion(prov, zlc, version);
                String previous = read(zlc, accountDn, ACCEPTANCE);
                EulaData receipt = parseAcceptance(previous);
                if (receipt != null && receipt.version > version) {
                    throw ServiceException.INVALID_REQUEST("A newer EULA has already been accepted", null);
                }
                if (receipt == null || receipt.version != version) {
                    String updated;
                    try {
                        updated = EulaData.acceptanceJson(version, Instant.now());
                    } catch (JSONException e) {
                        throw ServiceException.FAILURE("Unable to encode EULA acceptance", e);
                    }
                    if (!prov.getHelper().testAndModifyEntry(zlc, accountDn, filter(ACCEPTANCE, previous),
                            Collections.singletonMap(ACCEPTANCE, updated), account)) {
                        continue;
                    }
                }
                prov.reload(account, true);
                flushOnAllServers(CacheEntryType.account,
                        new CacheEntry[] {new CacheEntry(CacheEntryBy.id, account.getId())}, null);
                requireCurrentVersion(prov, zlc, version);
                return;
            }
            throw ServiceException.FAILURE("EULA acceptance changed concurrently; retry", null);
        } finally {
            LdapClient.closeContext(zlc);
        }
    }

    /**
     * Publishes an approved EULA from trusted patch code and invalidates each mailbox server's config cache.
     * Repeating the same version and content retries cache invalidation after a partial failure.
     *
     * @param version positive, monotonically increasing version
     * @param html approved EULA content
     * @throws ServiceException if publication or any server's cache invalidation fails
     */
    public static void publish(long version, String html) throws ServiceException {
        final String updated;
        try {
            updated = EulaData.documentJson(version, html);
        } catch (JSONException e) {
            throw ServiceException.INVALID_REQUEST("Invalid EULA document", e);
        }
        LdapProv prov = LdapProv.getInst();
        Config config = prov.getConfig();
        String dn = ((LdapEntry) config).getDN();
        ZLdapContext zlc = null;
        try {
            zlc = LdapClient.getContext(LdapServerType.MASTER, LdapUsage.MODIFY_GLOBALCONFIG);
            for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
                String previous = read(zlc, dn, DETAILS);
                EulaData old = parseDocument(previous);
                if (old != null && (old.version > version || (old.version == version && !old.value.equals(html)))) {
                    throw ServiceException.INVALID_REQUEST("EULA version must increase when content changes", null);
                }
                if (old == null || old.version != version) {
                    if (!prov.getHelper().testAndModifyEntry(zlc, dn, filter(DETAILS, previous),
                            Collections.singletonMap(DETAILS, updated), config)) {
                        continue;
                    }
                }
                prov.reload(config, true);
                flushOnAllServers(CacheEntryType.config, null, parseDocument(updated));
                requireCurrentVersion(prov, zlc, version);
                return;
            }
            throw ServiceException.FAILURE("EULA publication changed concurrently; retry", null);
        } finally {
            LdapClient.closeContext(zlc);
        }
    }

    private static void requireCurrentVersion(LdapProv prov, ZLdapContext zlc, long version)
            throws ServiceException {
        String dn = ((LdapEntry) prov.getConfig()).getDN();
        EulaData document = parseDocument(read(zlc, dn, DETAILS));
        if (document == null || document.version != version) {
            throw ServiceException.INVALID_REQUEST("EULA has changed or is not configured; fetch it again", null);
        }
    }

    private static String read(ZLdapContext zlc, String dn, String attr) throws ServiceException {
        return zlc.getAttributes(dn, new String[] {attr}).getAttrString(attr);
    }

    private static ZLdapFilter filter(String attr, String previous) throws ServiceException {
        ZLdapFilterFactory factory = ZLdapFilterFactory.getInstance();
        String expression = previous == null ? "(!" + factory.presenceFilter(attr) + ")"
                : factory.equalityFilter(attr, previous, true);
        return factory.fromFilterString(FilterId.TODO, expression);
    }

    private static EulaData parseDocument(String value) throws ServiceException {
        if (value == null) {
            return null;
        }
        try {
            return EulaData.document(value);
        } catch (JSONException e) {
            throw ServiceException.FAILURE("Invalid configured EULA", e);
        }
    }

    private static EulaData parseAcceptance(String value) throws ServiceException {
        if (value == null) {
            return null;
        }
        try {
            return EulaData.acceptance(value);
        } catch (JSONException e) {
            throw ServiceException.FAILURE("Invalid EULA acceptance", e);
        }
    }

    private static void flushOnAllServers(CacheEntryType type, CacheEntry[] entries, EulaData expected)
            throws ServiceException {
        Provisioning prov = Provisioning.getInstance();
        Map<String, Server> servers = new LinkedHashMap<>();
        Server local = prov.getLocalServer();
        if (local == null) {
            throw ServiceException.FAILURE("Cannot identify the local server for EULA cache invalidation", null);
        }
        servers.put(local.getId(), local);
        for (Server server : prov.getAllServers(Provisioning.SERVICE_MAILBOX)) {
            servers.put(server.getId(), server);
        }
        for (Server server : prov.getAllMailClientServers()) {
            servers.put(server.getId(), server);
        }
        SoapProvisioning soap = new SoapProvisioning();
        for (Server server : servers.values()) {
            soap.soapSetURI(URLUtil.getAdminURL(server, AdminConstants.ADMIN_SERVICE_URI, true));
            soap.soapZimbraAdminAuthenticate();
            soap.flushCache(type, entries);
            if (expected != null) {
                EulaData actual = parseDocument(soap.getConfig(DETAILS).getAttr(DETAILS));
                if (actual == null || actual.version != expected.version || !actual.value.equals(expected.value)) {
                    throw ServiceException.FAILURE("EULA cache has not refreshed on server " + server.getName(), null);
                }
            }
        }
    }

    static final class EulaStatus {
        final EulaData document;
        final boolean acceptanceRequired;

        EulaStatus(EulaData document, boolean acceptanceRequired) {
            this.document = document;
            this.acceptanceRequired = acceptanceRequired;
        }

        boolean shouldIncludeDocument(boolean includeCurrent) {
            return document != null && (acceptanceRequired || includeCurrent);
        }
    }
}
