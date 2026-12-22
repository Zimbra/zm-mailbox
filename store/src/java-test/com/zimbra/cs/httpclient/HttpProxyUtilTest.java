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

package com.zimbra.cs.httpclient;

import com.zimbra.cs.account.Provisioning;
import com.zimbra.cs.account.Server;
import org.apache.http.impl.client.HttpClientBuilder;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.powermock.core.classloader.annotations.PowerMockIgnore;
import org.powermock.core.classloader.annotations.PrepareForTest;
import org.powermock.modules.junit4.PowerMockRunner;
import org.powermock.reflect.Whitebox;
import static org.mockito.Mockito.verifyZeroInteractions;
import static org.powermock.api.mockito.PowerMockito.mock;
import static org.powermock.api.mockito.PowerMockito.mockStatic;
import static org.powermock.api.mockito.PowerMockito.when;

@RunWith(PowerMockRunner.class)
@PowerMockIgnore("javax.management.*")
@PrepareForTest(Provisioning.class)
public class HttpProxyUtilTest {

    private TestServer server;

    @Before
    public void setUp() throws Exception {
        Whitebox.setInternalState(HttpProxyUtil.class, "sProxyUrl", (String) null);
        mockStatic(Provisioning.class);
        Provisioning provisioning = mock(Provisioning.class);
        server = Whitebox.newInstance(TestServer.class);
        when(Provisioning.getInstance()).thenReturn(provisioning);
        when(provisioning.getLocalServer()).thenReturn(server);
    }

    @Test
    public void repeatedInvalidUrlDoesNotUseAnIncompleteCachedConfiguration() {
        server.url = "http://bad host:3128";
        HttpClientBuilder builder = mock(HttpClientBuilder.class);

        HttpProxyUtil.configureProxy(builder);
        HttpProxyUtil.configureProxy(builder);

        verifyZeroInteractions(builder);
    }

    private static final class TestServer extends Server {
        private String url;

        private TestServer() {
            super(null, null, null, null, null);
        }

        @Override
        public String getAttr(String name, String defaultValue) {
            return url;
        }
    }
}
