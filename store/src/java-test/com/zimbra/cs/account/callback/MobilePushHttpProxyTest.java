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

import com.zimbra.cs.account.Config;
import com.zimbra.cs.account.CacheExtension;
import com.zimbra.cs.account.Provisioning;
import com.zimbra.cs.account.Server;
import com.zimbra.cs.account.soap.SoapProvisioning;
import com.zimbra.cs.httpclient.URLUtil;
import com.zimbra.common.service.ServiceException;
import com.zimbra.soap.admin.type.CacheEntryType;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.powermock.core.classloader.annotations.PowerMockIgnore;
import org.powermock.core.classloader.annotations.PrepareForTest;
import org.powermock.modules.junit4.PowerMockRunner;
import org.powermock.reflect.Whitebox;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.mockito.Matchers.any;
import static org.mockito.Matchers.anyBoolean;
import static org.mockito.Matchers.anyString;
import static org.mockito.Matchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.times;
import static org.powermock.api.mockito.PowerMockito.mock;
import static org.powermock.api.mockito.PowerMockito.mockStatic;
import static org.powermock.api.mockito.PowerMockito.when;
import static org.powermock.api.mockito.PowerMockito.whenNew;

@RunWith(PowerMockRunner.class)
@PowerMockIgnore("javax.management.*")
@PrepareForTest({CacheExtension.class, Provisioning.class, URLUtil.class,
        MobilePushHttpProxy.class})
public class MobilePushHttpProxyTest {

    private MobilePushHttpProxy callback;
    private TestExtension extension;
    private TestServer server;
    private TestServer remote;
    private TestConfig global;
    private Provisioning provisioning;
    private SoapProvisioning soap;

    @Before
    public void setUp() throws Exception {
        mockStatic(CacheExtension.class);
        mockStatic(Provisioning.class);
        mockStatic(URLUtil.class);
        extension = new TestExtension();
        when(CacheExtension.getHandler("mobilePushProxy")).thenReturn(extension);
        callback = new MobilePushHttpProxy();
        global = Whitebox.newInstance(TestConfig.class);
        server = Whitebox.newInstance(TestServer.class);
        server.id = "local";
        remote = Whitebox.newInstance(TestServer.class);
        remote.id = "remote";
        provisioning = mock(Provisioning.class);
        when(Provisioning.getInstance()).thenReturn(provisioning);
        when(provisioning.getConfig()).thenReturn(global);
        when(provisioning.getLocalServer()).thenReturn(server);
        when(provisioning.getAllServers(Provisioning.SERVICE_MAILBOX)).thenReturn(Arrays.<Server>asList(server));
        soap = mock(SoapProvisioning.class);
        whenNew(SoapProvisioning.class).withNoArguments().thenReturn(soap);
        when(URLUtil.getAdminURL(any(Server.class), anyString(), anyBoolean())).thenReturn("https://example.test");
    }

    @Test
    public void globalAndLocalUpdatesRefreshTheExtension() throws Exception {
        callback.postModify(null, "zimbraMobileAppPushHttpProxyEnabled", global);
        callback.postModify(null, "zimbraMobileAppPushHttpProxyEnabled", server);
        assertEquals(2, extension.refreshes);
        verify(provisioning).flushCache(CacheEntryType.config, null);
        ArgumentCaptor<Provisioning.CacheEntry[]> entries = ArgumentCaptor.forClass(Provisioning.CacheEntry[].class);
        verify(provisioning).flushCache(eq(CacheEntryType.server), entries.capture());
        assertEquals("local", entries.getValue()[0].mEntryIdentity);
    }

    @Test
    public void remoteAndNullEntriesDoNotRefreshTheExtension() {
        callback.postModify(null, "zimbraMobileAppPushHttpProxyEnabled", remote);
        callback.postModify(null, "zimbraMobileAppPushHttpProxyEnabled", null);
        assertEquals(0, extension.refreshes);
    }

    @Test
    public void missingExtensionStillRefreshesConfigCache() throws Exception {
        when(CacheExtension.getHandler("mobilePushProxy")).thenReturn(null);
        when(provisioning.getAllServers(Provisioning.SERVICE_MAILBOX))
                .thenReturn(Arrays.<Server>asList(server, remote));
        final List<String> messages = new ArrayList<String>();
        AbstractAppender appender = new AbstractAppender("mobile-push-proxy-test", null, null, true, null) {
            @Override
            public void append(LogEvent event) {
                messages.add(event.getMessage().getFormattedMessage());
            }
        };
        Logger logger = (Logger) LogManager.getLogger("zimbra.pushnotification");
        Level originalLevel = logger.getLevel();
        appender.start();
        logger.addAppender(appender);
        logger.setLevel(Level.WARN);
        try {
            callback.postModify(null, "zimbraMobileAppPushHttpProxyEnabled", global);
            verify(provisioning).flushCache(CacheEntryType.config, null);
            assertTrue(messages.contains(
                    "Mobile push proxy refresh handler is not registered; local proxy was not refreshed"));
            verify(soap).flushCache("mobilePushProxy", null, false, false);
            assertEquals(0, extension.refreshes);
        } finally {
            logger.removeAppender(appender);
            logger.setLevel(originalLevel);
            appender.stop();
        }
    }

    @Test
    public void extensionFailureDoesNotEscapePostModify() {
        extension.fail = true;
        callback.postModify(null, "zimbraMobileAppPushHttpProxyEnabled", global);
        assertEquals(1, extension.refreshes);
    }

    @Test
    public void globalChangeNotifiesOtherServersAndServerChangeTargetsOnlyThatServer() throws Exception {
        when(provisioning.getAllServers(Provisioning.SERVICE_MAILBOX))
                .thenReturn(Arrays.<Server>asList(server, remote));
        callback.postModify(null, "zimbraHttpProxyURL", global);
        assertEquals(1, extension.refreshes);
        InOrder order = inOrder(soap);
        order.verify(soap).flushCache("config", null, false, false);
        order.verify(soap).flushCache("mobilePushProxy", null, false, false);

        soap = mock(SoapProvisioning.class);
        whenNew(SoapProvisioning.class).withNoArguments().thenReturn(soap);
        callback.postModify(null, "zimbraHttpProxyURL", remote);
        assertEquals(1, extension.refreshes);
        ArgumentCaptor<Provisioning.CacheEntry[]> entries = ArgumentCaptor.forClass(Provisioning.CacheEntry[].class);
        order = inOrder(soap);
        order.verify(soap).flushCache(eq("server"), entries.capture(), eq(false), eq(false));
        order.verify(soap).flushCache("mobilePushProxy", null, false, false);
        assertEquals("remote", entries.getValue()[0].mEntryIdentity);
    }

    @Test
    public void failedRemoteNotificationDoesNotPreventLocalRefresh() throws Exception {
        when(provisioning.getAllServers(Provisioning.SERVICE_MAILBOX))
                .thenReturn(Arrays.<Server>asList(remote, server));
        doThrow(ServiceException.FAILURE("test", null)).when(soap).soapZimbraAdminAuthenticate();
        callback.postModify(null, "zimbraHttpProxyURL", global);
        assertEquals(1, extension.refreshes);
    }

    @Test
    public void failedCacheFlushStillRefreshesProxyLocallyAndRemotely() throws Exception {
        when(provisioning.getAllServers(Provisioning.SERVICE_MAILBOX))
                .thenReturn(Arrays.<Server>asList(server, remote));
        doThrow(ServiceException.FAILURE("test", null)).when(provisioning).flushCache(CacheEntryType.config, null);
        doThrow(ServiceException.FAILURE("test", null)).when(soap).flushCache("config", null, false, false);

        callback.postModify(null, "zimbraHttpProxyURL", global);

        assertEquals(1, extension.refreshes);
        verify(soap).flushCache("mobilePushProxy", null, false, false);
    }

    @Test
    public void enablingWithoutEffectiveUrlIsRejected() throws Exception {
        Map<String, Object> attrs = new HashMap<String, Object>();
        attrs.put("zimbraMobileAppPushHttpProxyEnabled", "TRUE");
        try {
            callback.preModify(null, "zimbraMobileAppPushHttpProxyEnabled", "TRUE", attrs, server);
            fail("enabling without a proxy URL must fail");
        } catch (ServiceException e) {
            assertTrue(e.getMessage().contains("zimbraHttpProxyURL"));
        }
    }

    @Test
    public void enablingUsesInheritedOrSimultaneouslySetUrl() throws Exception {
        Map<String, Object> attrs = new HashMap<String, Object>();
        attrs.put("zimbraMobileAppPushHttpProxyEnabled", "TRUE");
        global.urls = new String[] {"http://proxy.example:3128"};
        callback.preModify(null, "zimbraMobileAppPushHttpProxyEnabled", "TRUE", attrs, server);
        global.urls = null;
        attrs.put("zimbraHttpProxyURL", "http://proxy.example:3128");
        callback.preModify(null, "zimbraMobileAppPushHttpProxyEnabled", "TRUE", attrs, server);
    }

    @Test
    public void enablingAcceptsCaseInsensitiveAttributeNamesAndAddedUrls() throws Exception {
        Map<String, Object> attrs = new HashMap<String, Object>();
        attrs.put("ZIMBRAMOBILEAPPPUSHHTTPPROXYENABLED", "TRUE");
        attrs.put("+ZIMBRAHTTPPROXYURL", "http://proxy.example:3128");
        callback.preModify(null, "ZIMBRAMOBILEAPPPUSHHTTPPROXYENABLED", "TRUE", attrs, global);
    }

    @Test
    public void enablingAcceptsMultipleProxyUrls() throws Exception {
        Map<String, Object> attrs = new HashMap<String, Object>();
        attrs.put("zimbraMobileAppPushHttpProxyEnabled", "TRUE");
        attrs.put("zimbraHttpProxyURL", new String[] {"http://first.example:3128", "http://second.example:3128"});
        callback.preModify(null, "zimbraMobileAppPushHttpProxyEnabled", "TRUE", attrs, global);
    }

    @Test
    public void enablingAfterRemovingOneOfMultipleUrlsIsAllowed() throws Exception {
        global.urls = new String[] {"http://first.example:3128", "http://second.example:3128"};
        Map<String, Object> attrs = new HashMap<String, Object>();
        attrs.put("zimbraMobileAppPushHttpProxyEnabled", "TRUE");
        attrs.put("-zimbraHttpProxyURL", "http://first.example:3128");
        callback.preModify(null, "zimbraMobileAppPushHttpProxyEnabled", "TRUE", attrs, global);
    }

    @Test
    public void enablingWhileRemovingAndAddingUrlsUsesResultingValues() throws Exception {
        global.urls = new String[] {"http://first.example:3128"};
        Map<String, Object> attrs = new HashMap<String, Object>();
        attrs.put("zimbraMobileAppPushHttpProxyEnabled", "TRUE");
        attrs.put("-zimbraHttpProxyURL", "http://first.example:3128");
        attrs.put("+zimbraHttpProxyURL", "http://second.example:3128");
        callback.preModify(null, "zimbraMobileAppPushHttpProxyEnabled", "TRUE", attrs, global);
    }

    @Test
    public void enablingWhileRemovingLastUrlIsRejectedButDisablingIsAllowed() throws Exception {
        Map<String, Object> attrs = new HashMap<String, Object>();
        global.urls = new String[] {"http://proxy.example:3128"};
        attrs.put("zimbraMobileAppPushHttpProxyEnabled", "TRUE");
        attrs.put("-zimbraHttpProxyURL", "http://proxy.example:3128");
        try {
            callback.preModify(null, "zimbraMobileAppPushHttpProxyEnabled", "TRUE", attrs, global);
            fail("enabling while removing the only URL must fail");
        } catch (ServiceException e) {
            assertTrue(e.getMessage().contains("zimbraHttpProxyURL"));
        }
        attrs.put("zimbraMobileAppPushHttpProxyEnabled", "FALSE");
        callback.preModify(null, "zimbraMobileAppPushHttpProxyEnabled", "FALSE", attrs, global);
    }

    @Test
    public void globalEnableRequiresGlobalUrlEvenWhenServerHasOne() throws Exception {
        server.urls = new String[] {"http://proxy.example:3128"};
        Map<String, Object> attrs = new HashMap<String, Object>();
        attrs.put("zimbraMobileAppPushHttpProxyEnabled", "TRUE");
        try {
            callback.preModify(null, "zimbraMobileAppPushHttpProxyEnabled", "TRUE", attrs, global);
            fail("global enabling requires a global URL");
        } catch (ServiceException e) {
            assertTrue(e.getMessage().contains("zimbraHttpProxyURL"));
        }
    }

    @Test
    public void removingServerUrlUsesInheritedUrlAndUrlOnlyUnsetIsAllowed() throws Exception {
        server.urls = new String[] {"http://server.example:3128"};
        global.urls = new String[] {"http://global.example:3128"};
        Map<String, Object> attrs = new HashMap<String, Object>();
        attrs.put("zimbraMobileAppPushHttpProxyEnabled", new String[] {"TRUE"});
        attrs.put("zimbraHttpProxyURL", "");
        callback.preModify(null, "zimbraMobileAppPushHttpProxyEnabled", "TRUE", attrs, server);
        attrs.remove("zimbraMobileAppPushHttpProxyEnabled");
        global.urls = null;
        callback.preModify(null, "zimbraHttpProxyURL", "", attrs, server);
    }

    @Test
    public void twoModifiedAttributesNotifyOnlyOnce() throws Exception {
        CallbackContext context = new CallbackContext(CallbackContext.Op.MODIFY);
        callback.postModify(context, "zimbraHttpProxyURL", global);
        callback.postModify(context, "zimbraMobileAppPushHttpProxyEnabled", global);
        assertEquals(1, extension.refreshes);
        verify(provisioning, times(1)).flushCache(CacheEntryType.config, null);
    }

    public static final class TestExtension extends CacheExtension {
        private int refreshes;
        private boolean fail;

        @Override
        public void flushCache() {
            refreshes++;
            if (fail) {
                throw new IllegalStateException("test failure");
            }
        }
    }

    private static final class TestConfig extends Config {
        private String[] urls;

        private TestConfig() {
            super(null, null);
        }

        @Override
        public String[] getMultiAttr(String name, boolean defaults) {
            return urls == null ? new String[0] : urls;
        }
    }

    private static final class TestServer extends Server {
        private String id;
        private String[] urls;

        private TestServer() {
            super(null, null, null, null, null);
        }

        @Override
        public String getId() {
            return id;
        }

        @Override
        public String[] getMultiAttr(String name, boolean defaults) {
            return urls == null ? new String[0] : urls;
        }
    }

}
