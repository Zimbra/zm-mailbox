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
import java.time.format.DateTimeParseException;

import org.json.JSONException;
import org.json.JSONObject;

final class EulaData {
    final long version;
    final String value;

    private EulaData(long version, String value) {
        this.version = version;
        this.value = value;
    }

    static EulaData document(String json) throws JSONException {
        JSONObject data = new JSONObject(json);
        long version = version(data);
        Object html = data.get("html");
        if (!(html instanceof String) || ((String) html).trim().isEmpty()) {
            throw new JSONException("EULA HTML must be a non-empty string");
        }
        return new EulaData(version, (String) html);
    }

    static EulaData acceptance(String json) throws JSONException {
        JSONObject data = new JSONObject(json);
        long version = version(data);
        Object acceptedAt = data.get("acceptedAt");
        if (!(acceptedAt instanceof String)) {
            throw new JSONException("EULA acceptance time must be a UTC timestamp");
        }
        try {
            Instant.parse((String) acceptedAt);
        } catch (DateTimeParseException e) {
            throw new JSONException("EULA acceptance time must be a UTC timestamp");
        }
        return new EulaData(version, (String) acceptedAt);
    }

    static String documentJson(long version, String html) throws JSONException {
        checkVersion(version);
        if (html == null || html.trim().isEmpty()) {
            throw new JSONException("EULA HTML must be a non-empty string");
        }
        return new JSONObject().put("version", version).put("html", html).toString();
    }

    static String acceptanceJson(long version, Instant acceptedAt) throws JSONException {
        checkVersion(version);
        return new JSONObject().put("version", version).put("acceptedAt", acceptedAt.toString()).toString();
    }

    static boolean acceptanceRequired(EulaData document, EulaData acceptance) {
        return document != null && (acceptance == null || acceptance.version != document.version);
    }

    private static long version(JSONObject data) throws JSONException {
        Object value = data.get("version");
        if (!(value instanceof Integer) && !(value instanceof Long)) {
            throw new JSONException("EULA version must be a positive integer");
        }
        long version = ((Number) value).longValue();
        checkVersion(version);
        return version;
    }

    private static void checkVersion(long version) throws JSONException {
        if (version <= 0) {
            throw new JSONException("EULA version must be a positive integer");
        }
    }
}
