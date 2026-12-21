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
package com.zimbra.soap.account;

import org.junit.Assert;
import org.junit.Test;

import com.zimbra.common.soap.AccountConstants;
import com.zimbra.common.soap.Element;
import com.zimbra.common.soap.Element.JSONElement;
import com.zimbra.common.soap.Element.XMLElement;
import com.zimbra.soap.JaxbUtil;
import com.zimbra.soap.account.message.AcceptEulaDetailsRequest;
import com.zimbra.soap.account.message.AcceptEulaDetailsResponse;
import com.zimbra.soap.account.message.GetEulaDetailsRequest;
import com.zimbra.soap.account.message.GetEulaDetailsResponse;

/**
 * Verifies EULA SOAP message wire shapes and JAXB registration.
 */
public class EulaDetailsMessageTest {
    private static final Element.ElementFactory[] FACTORIES = {XMLElement.mFactory, JSONElement.mFactory};

    @Test
    public void getRequestSupportsOmittedAndExplicitFlags() throws Exception {
        for (Element.ElementFactory factory : FACTORIES) {
            GetEulaDetailsRequest original = new GetEulaDetailsRequest();
            Element element = JaxbUtil.jaxbToElement(original, factory);
            Assert.assertNull(element.getAttribute("includeCurrent", null));
            GetEulaDetailsRequest result = JaxbUtil.elementToJaxb(element);
            Assert.assertNull(result.getIncludeCurrent());

            for (boolean flag : new boolean[] {false, true}) {
                original.setIncludeCurrent(flag);
                element = JaxbUtil.jaxbToElement(original, factory);
                Assert.assertEquals(flag, element.getAttributeBool("includeCurrent"));
                result = JaxbUtil.elementToJaxb(element);
                Assert.assertEquals(Boolean.valueOf(flag), result.getIncludeCurrent());
            }
        }
    }

    @Test
    public void getResponseSupportsOptionalCurrentDocument() throws Exception {
        for (Element.ElementFactory factory : FACTORIES) {
            GetEulaDetailsResponse original = new GetEulaDetailsResponse();
            original.setAcceptanceRequired(false);
            Element element = JaxbUtil.jaxbToElement(original, factory);
            Assert.assertEquals(AccountConstants.GET_EULA_DETAILS_RESPONSE, element.getQName());
            Assert.assertFalse(element.getAttributeBool("acceptanceRequired"));
            Assert.assertNull(element.getAttribute("version", null));
            Assert.assertNull(element.getOptionalElement("html"));
            GetEulaDetailsResponse result = JaxbUtil.elementToJaxb(element);
            Assert.assertFalse(result.isAcceptanceRequired());
            Assert.assertNull(result.getVersion());
            Assert.assertNull(result.getHtml());

            for (boolean required : new boolean[] {false, true}) {
                original.setAcceptanceRequired(required);
                original.setVersion(Long.MAX_VALUE);
                original.setHtml("<p>Terms &amp; conditions</p>");
                element = JaxbUtil.jaxbToElement(original, factory);
                Assert.assertEquals(required, element.getAttributeBool("acceptanceRequired"));
                Assert.assertEquals(Long.MAX_VALUE, element.getAttributeLong("version"));
                Assert.assertEquals("<p>Terms &amp; conditions</p>", element.getElement("html").getText());
                result = JaxbUtil.elementToJaxb(element);
                Assert.assertEquals(required, result.isAcceptanceRequired());
                Assert.assertEquals(Long.valueOf(Long.MAX_VALUE), result.getVersion());
                Assert.assertEquals(original.getHtml(), result.getHtml());
            }
        }
    }

    @Test
    public void acceptanceRequestAndEmptyResponseRoundTrip() throws Exception {
        for (Element.ElementFactory factory : FACTORIES) {
            AcceptEulaDetailsRequest original = new AcceptEulaDetailsRequest();
            original.setVersion(Long.MAX_VALUE);
            Element request = JaxbUtil.jaxbToElement(original, factory);
            Assert.assertEquals(AccountConstants.ACCEPT_EULA_DETAILS_REQUEST, request.getQName());
            Assert.assertEquals(Long.MAX_VALUE, request.getAttributeLong("version"));
            AcceptEulaDetailsRequest result = JaxbUtil.elementToJaxb(request);
            Assert.assertEquals(Long.MAX_VALUE, result.getVersion());

            Element response = JaxbUtil.jaxbToElement(new AcceptEulaDetailsResponse(), factory);
            Assert.assertEquals(AccountConstants.ACCEPT_EULA_DETAILS_RESPONSE, response.getQName());
            Assert.assertTrue(response.listAttributes().isEmpty());
            Assert.assertTrue(response.listElements().isEmpty());
            Assert.assertTrue(JaxbUtil.elementToJaxb(response) instanceof AcceptEulaDetailsResponse);
        }
    }
}
