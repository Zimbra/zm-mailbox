/*
 * ***** BEGIN LICENSE BLOCK *****
 * Zimbra Collaboration Suite, Network Edition.
 * Copyright (C) 2026 Synacor, Inc.  All Rights Reserved.
 * ***** END LICENSE BLOCK *****
 */

package com.zimbra.cs.service.account;

import com.zimbra.common.service.ServiceException;
import com.zimbra.common.soap.AccountConstants;
import com.zimbra.common.soap.Element;
import com.zimbra.common.soap.OAuthConstants;
import com.zimbra.common.util.RemoteIP;
import com.zimbra.soap.SoapServlet;
import java.util.HashMap;
import java.util.Map;
import javax.servlet.http.HttpServletRequest;
import org.junit.After;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;
import org.mockito.Mockito;

public class EndSessionOAuthTest {

    private EndSession endSession;

    private OAuthProvider mockProvider;

    private HttpServletRequest mockHttpRequest;

    private Map<String, Object> context;

    private Element requestElement;

    @Before
    public void setUp() {
        endSession = endSessionWithTrustedIPs("10.0.0.5");
        mockProvider = Mockito.mock(OAuthProvider.class);
        mockHttpRequest = Mockito.mock(HttpServletRequest.class);
        requestElement = new Element.XMLElement(AccountConstants.END_SESSION_REQUEST);
        context = new HashMap<String, Object>();
        context.put(SoapServlet.SERVLET_REQUEST, mockHttpRequest);
        Mockito.when(mockHttpRequest.getScheme()).thenReturn("https");
    }

    @After
    public void tearDown() {
        OAuthRegistry.registerProvider(null);
    }

    @Test
    public void testHandleOAuthRequestedProviderNullThrowsInvalidRequest() {
        Mockito.when(mockHttpRequest.getHeader(OAuthConstants.HEADER_AUTH_TYPE))
                .thenReturn(OAuthConstants.AUTH_TYPE_ZM_OAUTH2);
        OAuthRegistry.registerProvider(null);
        try {
            endSession.handle(requestElement, context);
            Assert.fail("Expected ServiceException when OAuthProvider is null");
        } catch (ServiceException e) {
            Assert.assertEquals("Missing OAuthProvider should produce INVALID_REQUEST",
                    ServiceException.INVALID_REQUEST, e.getCode());
        }
    }

    @Test
    public void testHandleOAuthRequestedProviderRuntimeExceptionPropagates() throws Exception {
        Mockito.when(mockHttpRequest.getHeader(OAuthConstants.HEADER_AUTH_TYPE))
                .thenReturn(OAuthConstants.AUTH_TYPE_ZM_OAUTH2);
        OAuthRegistry.registerProvider(mockProvider);
        RuntimeException expected = new RuntimeException("Simulated cred_store DB failure");
        Mockito.doThrow(expected).when(mockProvider).handleLogout(requestElement);
        try {
            endSession.handle(requestElement, context);
            Assert.fail("Expected the provider exception to propagate");
        } catch (RuntimeException actual) {
            Assert.assertSame("Provider exception should propagate without wrapping", expected, actual);
        }
        Mockito.verify(mockProvider).handleLogout(requestElement);
    }

    private EndSession endSessionWithTrustedIPs(final String... trustedIPs) {
        return new EndSession() {
            @Override
            protected RemoteIP.TrustedIPs getOAuthTrustedIPs() {
                return new RemoteIP.TrustedIPs(trustedIPs);
            }
        };
    }

    private void prepareOAuthRequest(String scheme, String remoteAddress, String forwardedProtocol) {
        Mockito.when(mockHttpRequest.getHeader(OAuthConstants.HEADER_AUTH_TYPE))
                .thenReturn(OAuthConstants.AUTH_TYPE_ZM_OAUTH2);
        Mockito.when(mockHttpRequest.getScheme()).thenReturn(scheme);
        Mockito.when(mockHttpRequest.getRemoteAddr()).thenReturn(remoteAddress);
        Mockito.when(mockHttpRequest.getHeader(RemoteIP.X_ORIGINATING_PROTOCOL_HEADER))
                .thenReturn(forwardedProtocol);
        OAuthRegistry.registerProvider(mockProvider);
    }

    @Test
    public void testPlainHttpLogoutIsRejectedBeforeCallingProvider() throws Exception {
        prepareOAuthRequest("http", "203.0.113.9", null);

        try {
            endSession.handle(requestElement, context);
            Assert.fail("Expected plain HTTP OAuth logout to be rejected");
        } catch (ServiceException e) {
            Assert.assertEquals(ServiceException.INVALID_REQUEST, e.getCode());
        }

        Mockito.verify(mockProvider, Mockito.never()).handleLogout(requestElement);
    }

    @Test
    public void testTrustedProxyForwardedHttpsAllowsLogout() throws Exception {
        prepareOAuthRequest("http", "10.0.0.5", "https");

        endSession.handle(requestElement, context);

        Mockito.verify(mockProvider).handleLogout(requestElement);
    }

    @Test
    public void testTrustedProxyReportingHttpRejectsLogout() throws Exception {
        prepareOAuthRequest("http", "10.0.0.5", "http");

        try {
            endSession.handle(requestElement, context);
            Assert.fail("Expected proxy-reported HTTP OAuth logout to be rejected");
        } catch (ServiceException e) {
            Assert.assertEquals(ServiceException.INVALID_REQUEST, e.getCode());
        }

        Mockito.verify(mockProvider, Mockito.never()).handleLogout(requestElement);
    }

    @Test
    public void testUntrustedClientCannotClaimForwardedHttps() throws Exception {
        prepareOAuthRequest("http", "203.0.113.9", "https");

        try {
            endSession.handle(requestElement, context);
            Assert.fail("Expected untrusted forwarded-protocol header to be ignored");
        } catch (ServiceException e) {
            Assert.assertEquals(ServiceException.INVALID_REQUEST, e.getCode());
        }

        Mockito.verify(mockProvider, Mockito.never()).handleLogout(requestElement);
    }
}
