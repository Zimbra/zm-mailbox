/*
 * ***** BEGIN LICENSE BLOCK *****
 * Zimbra Collaboration Suite Server
 * Copyright (C) 2008, 2009, 2010, 2013, 2014, 2016, 2018 Synacor, Inc.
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

import com.zimbra.common.account.Key;
import com.zimbra.common.account.Key.AccountBy;
import com.zimbra.common.service.ServiceException;
import com.zimbra.common.soap.AccountConstants;
import com.zimbra.common.soap.Element;
import com.zimbra.common.util.StringUtil;
import com.zimbra.common.util.ZimbraLog;
import com.zimbra.cs.account.Account;
import com.zimbra.cs.account.AuthToken;
import com.zimbra.cs.account.AuthTokenException;
import com.zimbra.cs.account.Domain;
import com.zimbra.cs.account.Provisioning;
import com.zimbra.cs.account.Server;
import com.zimbra.cs.service.util.OAuthUtil;
import com.zimbra.cs.session.Session;
import com.zimbra.cs.session.SessionCache;
import com.zimbra.cs.session.SoapSession;
import com.zimbra.soap.JaxbUtil;
import com.zimbra.soap.SoapServlet;
import com.zimbra.soap.ZimbraSoapContext;
import com.zimbra.soap.account.message.EndSessionRequest;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import static com.zimbra.common.soap.OAuthConstants.AUTH_TYPE_ZM_OAUTH2;

/**
 * End the current session immediately cleaning up all resources used by the session including the notification buffer
 * and logging the session out from IM if applicable
 */
public class EndSession extends AccountDocumentHandler {

    @Override
    public boolean needsAuth(Map<String, Object> context) {
        if (OAuthUtil.isOAuthRequested(null, context)) {
            return false;
        }
        return super.needsAuth(context);
    }

    @Override
    public Element handle(Element request, Map<String, Object> context) throws ServiceException {
        ZimbraSoapContext zsc = getZimbraSoapContext(context);
        EndSessionRequest req = JaxbUtil.elementToJaxb(request);
        Account account;

        if (OAuthUtil.isOAuthRequested(request, context)) {
            if (!isOAuthTransportSecure(context)) {
                throw ServiceException.INVALID_REQUEST("HTTPS is required for OAuth token requests", null);
            }
            Account acct = getRequestedAccount(request);

            if (acct != null) {
                Server server = Provisioning.getInstance().getServer(acct);
                Server localServer = Provisioning.getInstance().getLocalServer();
                if (server != null && localServer != null && !server.getId().equals(localServer.getId())) {
                    ZimbraLog.account.debug("Proxying OAuth auth request for account=%s to target server=%s",
                            acct.getName(), server.getName());
                    zsc.setAuthType(AUTH_TYPE_ZM_OAUTH2);
                    return proxyRequest(request, context, server);
                }
            }
            OAuthProvider provider = OAuthRegistry.getProvider();
            if (provider != null) {
                provider.handleLogout(request);
            } else {
                throw ServiceException.INVALID_REQUEST("OAuth provider is not registered", null);
            }
        } else {
            account = getAuthenticatedAccount(zsc);
            String sessionId = req.getSessionId();
            boolean clearCookies = req.isLogOff();
            boolean clearAllSessions = req.isClearAllSoapSessions();
            boolean excludeCurrrentSession = req.isExcludeCurrentSession();
            if (clearAllSessions) {
                String currentSessionId = null;
                if (excludeCurrrentSession && zsc.hasSession()) {
                    Session currentSession = getSession(zsc);
                    currentSessionId = currentSession.getSessionId();
                }
                Collection<Session> sessionCollection = SessionCache.getSoapSessions(account.getId());
                if (sessionCollection != null) {
                    List<Session> sessions = new ArrayList<Session>(sessionCollection);
                    Iterator<Session> itr = sessions.iterator();
                    while (itr.hasNext()) {
                        Session session = itr.next();
                        itr.remove();
                        clearSession(session, currentSessionId);
                    }
                }
            } else if (!StringUtil.isNullOrEmpty(sessionId)) {
                Session s = SessionCache.lookup(sessionId, account.getId());
                if (s == null) {
                    throw ServiceException.FAILURE("Failed to find session with given sessionId", null);
                } else {
                    clearSession(s, null);
                }
            } else {
                if (zsc.hasSession()) {
                    Session s = getSession(zsc);
                    endSession(s);
                }
                if (clearCookies || account.isForceClearCookies()) {
                    context.put(SoapServlet.INVALIDATE_COOKIES, true);
                    try {
                        AuthToken at = zsc.getAuthToken();
                        HttpServletRequest httpReq = (HttpServletRequest) context.get(SoapServlet.SERVLET_REQUEST);
                        HttpServletResponse httpResp = (HttpServletResponse) context.get(SoapServlet.SERVLET_RESPONSE);
                        at.encode(httpReq, httpResp, true);
                        at.deRegister();
                    } catch (AuthTokenException e) {
                        throw ServiceException.FAILURE("Failed to de-register an auth token", e);
                    }
                }
            }
        }
        Element response = zsc.createElement(AccountConstants.END_SESSION_RESPONSE);
        return response;
    }

    private Account getRequestedAccount(Element request) throws ServiceException {
        Element acctEl = request.getOptionalElement(AccountConstants.E_ACCOUNT);
        if (acctEl == null) {
            return null;
        }
        Provisioning prov = Provisioning.getInstance();
        String acctValue = acctEl.getText();
        AccountBy acctBy = AccountBy.fromString(acctEl.getAttribute(AccountConstants.A_BY, AccountBy.name.name()));
        if (acctBy == AccountBy.name) {
            Element virtualHostEl = request.getOptionalElement(AccountConstants.E_VIRTUAL_HOST);
            String virtualHost = virtualHostEl == null ? null : virtualHostEl.getText().toLowerCase();
            if (virtualHost != null && acctValue.indexOf('@') == -1) {
                Domain d = prov.get(Key.DomainBy.virtualHostname, virtualHost);
                if (d != null) {
                    acctValue = acctValue + "@" + d.getName();
                }
            }
        }
        return prov.get(acctBy, acctValue);
    }

    private void clearSession(Session session, String currentSessionId) throws ServiceException {
        if (session instanceof SoapSession && !session.getSessionId().equalsIgnoreCase(currentSessionId)) {
            AuthToken at = ((SoapSession) session).getAuthToken();
            if (at != null) {
                try {
                    at.deRegister();
                } catch (AuthTokenException e) {
                    throw ServiceException.FAILURE("Failed to de-register an auth token", e);
                }
            }
            endSession(session);
        }
    }

}
