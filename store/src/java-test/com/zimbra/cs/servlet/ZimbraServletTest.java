/*
 * ***** BEGIN LICENSE BLOCK *****
 * Zimbra Collaboration Suite Server
 * Copyright (C) 2011, 2013, 2014, 2016 Synacor, Inc.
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
package com.zimbra.cs.servlet;

import com.zimbra.common.service.ServiceException;
import java.net.URL;
import java.util.Collections;
import javax.servlet.http.HttpServletRequest;
import org.apache.http.client.methods.HttpGet;
import org.apache.http.impl.client.BasicCookieStore;
import org.junit.Assert;
import org.junit.Ignore;
import org.junit.Test;
import org.mockito.Mockito;
import com.zimbra.cs.account.Provisioning;
import com.zimbra.cs.service.MockHttpServletRequest;
import com.zimbra.cs.service.MockHttpServletResponse;

public class ZimbraServletTest {
    
    private static String uri = "/Briefcase/上的发生的发";

    @Ignore("until bug 60345 is fixed")
    @Test
    public void proxyTest() throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest("test".getBytes("UTF-8"), new URL("http://localhost:7070/user1"+uri), "");
        MockHttpServletResponse resp = new MockHttpServletResponse();
        ZimbraServlet.proxyServletRequest(req, resp, Provisioning.getInstance().getLocalServer(), uri, null);
    }

    @Test
    public void proxyServletRequestForwardsSupportedHeaders() throws Exception {
        HttpServletRequest req = Mockito.mock(HttpServletRequest.class);
        Mockito.when(req.getCookies()).thenReturn(null);
        Mockito.when(req.getRequestURI()).thenReturn("/Calendar");
        Mockito.when(req.getQueryString()).thenReturn(null);
        Mockito.when(req.getHeaderNames()).thenReturn(Collections.enumeration(java.util.Arrays.asList(
                "X-Test-Header", "Content-Type", "Authorization", "Content-Length", "Host",
                "X-Zimbra-Hopcount")));
        Mockito.when(req.getHeader("X-Test-Header")).thenReturn("test-value");
        Mockito.when(req.getHeader("Content-Type")).thenReturn("text/calendar");
        Mockito.when(req.getHeader("Authorization")).thenReturn("Bearer test-token");
        Mockito.when(req.getHeader("Content-Length")).thenReturn("123");
        Mockito.when(req.getHeader("Host")).thenReturn("mail.example.com");
        Mockito.when(req.getHeader("X-Zimbra-Hopcount")).thenReturn("3");

        HttpGet method = new HttpGet("http://localhost/Calendar");
        MockHttpServletResponse resp = new MockHttpServletResponse();

        try {
            ZimbraServlet.proxyServletRequest(req, resp, method, new BasicCookieStore());
            Assert.fail("Expected TOO_MANY_HOPS for hop count 3");
        } catch (ServiceException e) {
            Assert.assertEquals(ServiceException.TOO_MANY_HOPS("too many hops").getCode(), e.getCode());
        }

        Assert.assertEquals("test-value", method.getFirstHeader("X-Test-Header").getValue());
        Assert.assertEquals("text/calendar", method.getFirstHeader("Content-Type").getValue());
        Assert.assertEquals("Bearer test-token", method.getFirstHeader("Authorization").getValue());
        Assert.assertNull(method.getFirstHeader("Content-Length"));
        Assert.assertNull(method.getFirstHeader("Host"));
    }
}
