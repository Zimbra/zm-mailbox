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

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * Single-node store, used when memcached is not connected. In a cluster the node that serves
 * /samlreceiver may differ from the node that serves SOAP, so this store breaks single use there.
 */
final class InMemoryZcoCredentialStore implements ZcoCredentialStore {

    private static final class Entry {
        final String value;
        final long evictAt;

        Entry(String value, long evictAt) {
            this.value = value;
            this.evictAt = evictAt;
        }
    }

    private final ConcurrentMap<String, Entry> map = new ConcurrentHashMap<>();

    @Override
    public boolean put(String key, String value, long ttlMs) {
        final long now = System.currentTimeMillis();
        map.values().removeIf(e -> e.evictAt < now);   // cheap sweep on write
        map.put(key, new Entry(value, now + ttlMs));
        return true;
    }

    @Override
    public String get(String key) {
        final Entry e = map.get(key);
        if (e == null) {
            return null;
        }
        if (e.evictAt < System.currentTimeMillis()) {
            map.remove(key, e);
            return null;
        }
        return e.value;
    }

    @Override
    public boolean delete(String key) {
        final Entry e = map.remove(key);               // atomic: one winner
        return e != null && e.evictAt >= System.currentTimeMillis();
    }
}
