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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.time.Instant;

import org.json.JSONException;
import org.junit.Test;

public class EulaDataTest {
    @Test
    public void documentRoundTripsHtml() throws Exception {
        String html = "<p>Example \"terms\" &amp; conditions</p>";
        EulaData document = EulaData.document(EulaData.documentJson(2, html));
        assertEquals(2, document.version);
        assertEquals(html, document.value);
    }

    @Test
    public void acceptanceRoundTripsUtcTime() throws Exception {
        Instant acceptedAt = Instant.parse("2026-12-18T11:16:00Z");
        EulaData acceptance = EulaData.acceptance(EulaData.acceptanceJson(2, acceptedAt));
        assertEquals(2, acceptance.version);
        assertEquals(acceptedAt.toString(), acceptance.value);
    }

    @Test
    public void acceptanceDependsOnCurrentVersion() throws Exception {
        EulaData document = EulaData.document("{\"version\":2,\"html\":\"terms\"}");
        EulaData earlier = EulaData.acceptance("{\"version\":1,\"acceptedAt\":\"2026-12-18T11:16:00Z\"}");
        EulaData current = EulaData.acceptance("{\"version\":2,\"acceptedAt\":\"2026-12-18T11:16:00Z\"}");
        assertFalse(EulaData.acceptanceRequired(null, null));
        assertTrue(EulaData.acceptanceRequired(document, null));
        assertTrue(EulaData.acceptanceRequired(document, earlier));
        assertFalse(EulaData.acceptanceRequired(document, current));
    }

    @Test
    public void currentDocumentCanBeIncludedForReadOnlyViewing() throws Exception {
        EulaData document = EulaData.document("{\"version\":2,\"html\":\"terms\"}");
        EulaService.EulaStatus accepted = new EulaService.EulaStatus(document, false);
        EulaService.EulaStatus needsAcceptance = new EulaService.EulaStatus(document, true);
        EulaService.EulaStatus disabled = new EulaService.EulaStatus(null, false);

        assertFalse(accepted.shouldIncludeDocument(false));
        assertTrue(accepted.shouldIncludeDocument(true));
        assertTrue(needsAcceptance.shouldIncludeDocument(false));
        assertTrue(needsAcceptance.shouldIncludeDocument(true));
        assertFalse(disabled.shouldIncludeDocument(true));
    }

    @Test(expected = JSONException.class)
    public void rejectsFractionalVersion() throws Exception {
        EulaData.document("{\"version\":1.5,\"html\":\"terms\"}");
    }

    @Test(expected = JSONException.class)
    public void rejectsZeroVersion() throws Exception {
        EulaData.document("{\"version\":0,\"html\":\"terms\"}");
    }

    @Test(expected = JSONException.class)
    public void rejectsEmptyHtml() throws Exception {
        EulaData.document("{\"version\":1,\"html\":\" \"}");
    }

    @Test(expected = JSONException.class)
    public void rejectsMalformedAcceptanceTime() throws Exception {
        EulaData.acceptance("{\"version\":1,\"acceptedAt\":\"not-a-time\"}");
    }
}
