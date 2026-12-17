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

/**
 * Short-lived key/value store behind the ZCO exchange credential and the AuthnRequest correlation record.
 * Values are plain strings so any shared backend can hold them. delete() must be atomic: when two callers
 * race to delete the same key, exactly one of them gets true.
 */
interface ZcoCredentialStore {

    /** Stores the value with a time to live. Returns false when the backend could not take it. */
    boolean put(String key, String value, long ttlMs);

    /** Returns the value, or null when the key is unknown or expired. */
    String get(String key);

    /** Removes the key. Returns true only for the single caller that actually removed it. */
    boolean delete(String key);
}
