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

import java.util.Map;

import javax.servlet.ServletRequest;

import com.zimbra.common.account.Key;
import com.zimbra.common.account.Key.AccountBy;
import com.zimbra.common.service.ServiceException;
import com.zimbra.common.soap.AccountConstants;
import com.zimbra.common.soap.Element;
import com.zimbra.common.util.ZimbraLog;
import com.zimbra.cs.account.Account;
import com.zimbra.cs.account.AccountServiceException.AuthFailedServiceException;
import com.zimbra.cs.account.AuthToken;
import com.zimbra.cs.account.Domain;
import com.zimbra.cs.account.Provisioning;
import com.zimbra.cs.account.auth.zco.ZcoExchangeCredentialService;
import com.zimbra.cs.listeners.AuthListener;
import com.zimbra.cs.service.AuthProvider;
import com.zimbra.cs.servlet.CsrfFilter;
import com.zimbra.cs.util.AccountUtil;
import com.zimbra.soap.SoapEngine;
import com.zimbra.soap.SoapServlet;
import com.zimbra.soap.ZimbraSoapContext;

/**
 * Handler for ExchangeAuthRequest: redeems the single-use credential that the SAML login handed to the loopback
 * listener of a native client (ZCO or Zimbra Desktop) and answers with the same AuthResponse as AuthRequest.
 */
public class ExchangeAuth extends Auth {

    /** The <code>client</code> value for the Zimbra Connector for Outlook. This is the default. */
    static final String CLIENT_ZCO = "zco";
    /** The <code>client</code> value for Zimbra Desktop. */
    static final String CLIENT_DESKTOP = "zd";

    @Override
    public Element handle(Element request, Map<String, Object> context) throws ServiceException {
        final ZimbraSoapContext zsc = getZimbraSoapContext(context);
        final Provisioning prov = Provisioning.getInstance();

        final Account account;
        try {
            final String audience = audienceFor(request.getAttribute(AccountConstants.A_CLIENT, null));
            final String credential = request.getAttribute(AccountConstants.E_CREDENTIAL, null);
            final String verifier = request.getAttribute(AccountConstants.E_VERIFIER, null);
            final Account requested = resolveRequestedAccount(prov, request);
            if (requested == null && request.getOptionalElement(AccountConstants.E_ACCOUNT) != null) {
                // The client named an account that does not resolve. For Desktop the account is optional, so a
                // null would otherwise mean "skip the check". Naming an account and getting it wrong must fail.
                throw rejected("account-unresolved");
            }
            account = ZcoExchangeCredentialService.getInstance().redeem(credential, verifier, requested, audience);
        } catch (AuthFailedServiceException e) {
            AuthListener.invokeOnException(e);
            throw e;
        }
        AccountUtil.addAccountToLogContext(prov, account.getId(), ZimbraLog.C_NAME, ZimbraLog.C_ID, null);

        // The session token is minted only now, after the credential is consumed.
        final AuthToken at = AuthProvider.getAuthToken(account);

        final ServletRequest httpReq = (ServletRequest) context.get(SoapServlet.SERVLET_REQUEST);
        httpReq.setAttribute(CsrfFilter.AUTH_TOKEN, at);   // as AuthRequest does, for the CSRF filter

        AuthListener.invokeOnSuccess(account);
        ZimbraLog.security.info("ZCO exchange succeeded: account=%s src=%s", account.getId(),
                context.get(SoapEngine.ORIG_REQUEST_IP));
        return doResponse(request, at, zsc, context, account, false, null, null);
    }

    /**
     * Maps the request's <code>client</code> attribute to the credential audience. An absent attribute means ZCO.
     * Any other value is rejected with the same generic failure as every other error, without saying why.
     */
    static String audienceFor(String client) throws AuthFailedServiceException {
        if (client == null || CLIENT_ZCO.equals(client)) {
            return ZcoExchangeCredentialService.AUDIENCE_ZCO;
        }
        if (CLIENT_DESKTOP.equals(client)) {
            return ZcoExchangeCredentialService.AUDIENCE_DESKTOP;
        }
        throw rejected("unknown-client");
    }

    private static AuthFailedServiceException rejected(String reason) {
        ZimbraLog.security.warn("ZCO exchange rejected: reason=%s", reason);
        return AuthFailedServiceException.AUTH_FAILED("ZCO exchange failed");
    }

    /**
     * Resolves the {@code <account>} element the way AuthRequest does: by name unless told otherwise,
     * completing a bare name from the virtual host. Returns null when the element is absent or does not
     * resolve. The service decides what a missing account means for the client kind.
     */
    private static Account resolveRequestedAccount(Provisioning prov, Element request) {
        try {
            final Element acctEl = request.getOptionalElement(AccountConstants.E_ACCOUNT);
            if (acctEl == null) {
                return null;
            }
            String value = acctEl.getText();
            final AccountBy by = AccountBy.fromString(acctEl.getAttribute(AccountConstants.A_BY, AccountBy.name.name()));
            if (value == null || value.isEmpty()) {
                return null;
            }
            if (by == AccountBy.name) {
                final Element virtualHostEl = request.getOptionalElement(AccountConstants.E_VIRTUAL_HOST);
                final String virtualHost = virtualHostEl == null ? null : virtualHostEl.getText().toLowerCase();
                if (virtualHost != null && value.indexOf('@') == -1) {
                    final Domain d = prov.get(Key.DomainBy.virtualHostname, virtualHost);
                    if (d != null) {
                        value = value + "@" + d.getName();
                    }
                }
            }
            return prov.get(by, value);
        } catch (ServiceException e) {
            ZimbraLog.security.warn("ZCO exchange: account element did not resolve");
            return null;
        }
    }
}
