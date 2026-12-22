/*
 * ***** BEGIN LICENSE BLOCK *****
 * Zimbra Collaboration Suite Server
 * Copyright (C) 2026 Synacor, Inc.
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software Foundation,
 * version 2 of the License.
 * ***** END LICENSE BLOCK *****
 */

package com.zimbra.cs.account.callback;

import com.zimbra.common.account.Key;
import com.zimbra.common.service.ServiceException;
import com.zimbra.common.soap.AdminConstants;
import com.zimbra.common.util.ZimbraLog;
import com.zimbra.cs.account.AttributeCallback;
import com.zimbra.cs.account.CacheExtension;
import com.zimbra.cs.account.Config;
import com.zimbra.cs.account.Entry;
import com.zimbra.cs.account.Provisioning;
import com.zimbra.cs.account.Server;
import com.zimbra.cs.account.soap.SoapProvisioning;
import com.zimbra.cs.httpclient.URLUtil;
import com.zimbra.soap.admin.type.CacheEntryType;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/** Validates and refreshes mobile push proxy settings after attribute changes. */
public class MobilePushHttpProxy extends AttributeCallback {

    private static final String ZIMBRA_MOBILE_APP_PROXY_FLAG = Provisioning.A_zimbraMobileAppPushHttpProxyEnabled;
    private static final String PROXY_CACHE = "mobilePushProxy";

    @Override
    public void preModify(CallbackContext context, String attrName, Object value,
            Map attrsToModify, Entry entry) throws ServiceException {
        if (!ZIMBRA_MOBILE_APP_PROXY_FLAG.equalsIgnoreCase(attrName)) {
            return;
        }
        Map<String, Object> modifications = new TreeMap<String, Object>(String.CASE_INSENSITIVE_ORDER);
        for (Object key : attrsToModify.keySet()) {
            modifications.put((String) key, attrsToModify.get(key));
        }
        SingleValueMod enabled = singleValueMod(modifications, ZIMBRA_MOBILE_APP_PROXY_FLAG);
        if (!enabled.setting() || !"TRUE".equalsIgnoreCase(enabled.value())) {
            return;
        }
        String proxyAttr = Provisioning.A_zimbraHttpProxyURL;
        Set<String> urls = entry == null ? new HashSet<String>()
                : new HashSet<String>(Arrays.asList(entry.getMultiAttr(proxyAttr, false)));
        if (modifications.containsKey(proxyAttr)) {
            urls.clear();
            Object replacement = modifications.get(proxyAttr);
            if (replacement != null && !replacement.equals("")) {
                urls.addAll(getMultiValue(replacement));
            }
        }
        Object removed = modifications.get("-" + proxyAttr);
        if (removed != null) {
            getMultiValue(removed).forEach(urls::remove);
        }
        Object added = modifications.get("+" + proxyAttr);
        if (added != null) {
            urls.addAll(getMultiValue(added));
        }
        if (urls.isEmpty() && !(entry instanceof Config)) {
            urls.addAll(Arrays.asList(Provisioning.getInstance().getConfig().getMultiAttr(proxyAttr, false)));
        }
        if (!hasUrl(urls)) {
            throw ServiceException.INVALID_REQUEST(
                    "zimbraHttpProxyURL must be set before enabling zimbraMobileAppPushHttpProxyEnabled", null);
        }
    }

    @Override
    public void postModify(CallbackContext context, String attrName, Entry entry) {
        if (!(entry instanceof Config) && !(entry instanceof Server)) {
            return;
        }
        if (context != null && context.isDoneAndSetIfNot(MobilePushHttpProxy.class)) {
            return;
        }
        try {
            Provisioning provisioning = Provisioning.getInstance();
            String localId = provisioning.getLocalServer().getId();
            CacheEntryType cacheType = entry instanceof Config ? CacheEntryType.config : CacheEntryType.server;
            Provisioning.CacheEntry[] entries = entry instanceof Config ? null
                    : new Provisioning.CacheEntry[] {
                            new Provisioning.CacheEntry(Key.CacheEntryBy.id, ((Server) entry).getId()) };
            try {
                provisioning.flushCache(cacheType, entries);
            } catch (ServiceException e) {
                ZimbraLog.pushnotification.warn("Unable to refresh local %s cache after mobile push proxy change",
                        cacheType, e);
            }
            if (entry instanceof Config || localId.equals(((Server) entry).getId())) {
                CacheExtension handler = CacheExtension.getHandler(PROXY_CACHE);
                if (handler != null) {
                    try {
                        handler.flushCache();
                    } catch (ServiceException | RuntimeException | UnsatisfiedLinkError e) {
                        ZimbraLog.pushnotification.warn("Unable to refresh local mobile push proxy", e);
                    }
                } else {
                    ZimbraLog.pushnotification.warn(
                            "Mobile push proxy refresh handler is not registered; local proxy was not refreshed");
                }
            }
            for (Server server : provisioning.getAllServers(Provisioning.SERVICE_MAILBOX)) {
                if (localId.equals(server.getId())
                        || (entry instanceof Server && !server.getId().equals(((Server) entry).getId()))) {
                    continue;
                }
                try {
                    SoapProvisioning soap = new SoapProvisioning();
                    soap.soapSetURI(URLUtil.getAdminURL(server, AdminConstants.ADMIN_SERVICE_URI, true));
                    soap.soapZimbraAdminAuthenticate();
                    try {
                        soap.flushCache(cacheType.name(), entries, false, false);
                    } catch (ServiceException e) {
                        ZimbraLog.pushnotification.warn("Unable to refresh %s cache on server %s",
                                cacheType, server.getName(), e);
                    }
                    try {
                        soap.flushCache(PROXY_CACHE, null, false, false);
                    } catch (ServiceException e) {
                        ZimbraLog.pushnotification.warn("Unable to refresh mobile push proxy on server %s",
                                server.getName(), e);
                    }
                } catch (ServiceException | RuntimeException e) {
                    ZimbraLog.pushnotification.warn("Unable to notify server %s of mobile push proxy change",
                            server.getName(), e);
                }
            }
        } catch (ServiceException | RuntimeException e) {
            ZimbraLog.pushnotification.warn("Unable to refresh mobile push proxy after attribute change", e);
        } catch (UnsatisfiedLinkError e) {
            ZimbraLog.pushnotification.warn("Unable to refresh mobile push proxy: incompatible native library", e);
        }
    }

    private static boolean hasUrl(Set<String> urls) {
        for (String url : urls) {
            if (url != null && !url.trim().isEmpty()) {
                return true;
            }
        }
        return false;
    }

}
