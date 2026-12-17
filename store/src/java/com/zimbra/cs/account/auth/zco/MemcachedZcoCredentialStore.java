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

import com.zimbra.common.util.memcached.ZimbraMemcachedClient;
import com.zimbra.cs.memcached.MemcachedConnector;

/**
 * Cluster-wide store on top of memcached. The acknowledged delete reports whether the key existed, so only the
 * caller that removes it proceeds.
 */
final class MemcachedZcoCredentialStore implements ZcoCredentialStore {

    private static final String KEY_PREFIX = "zco-exchange:";

    @Override
    public boolean put(String key, String value, long ttlMs) {
        final int ttlSec = (int) Math.max(1, (ttlMs + 999) / 1000);
        return MemcachedConnector.getClient().put(KEY_PREFIX + key, value, ttlSec,
                ZimbraMemcachedClient.DEFAULT_TIMEOUT, true);
    }

    @Override
    public String get(String key) {
        final Object v = MemcachedConnector.getClient().get(KEY_PREFIX + key);
        return v instanceof String ? (String) v : null;
    }

    @Override
    public boolean delete(String key) {
        return MemcachedConnector.getClient().remove(KEY_PREFIX + key, true);
    }
}
