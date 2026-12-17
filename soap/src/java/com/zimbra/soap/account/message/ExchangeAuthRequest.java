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
package com.zimbra.soap.account.message;

import javax.xml.bind.annotation.XmlAttribute;
import javax.xml.bind.annotation.XmlElement;
import javax.xml.bind.annotation.XmlRootElement;
import javax.xml.bind.annotation.XmlType;

import com.zimbra.common.soap.AccountConstants;
import com.zimbra.soap.type.AccountSelector;

/**
 * @zm-api-command-auth-required false
 * @zm-api-command-admin-auth-required false
 * @zm-api-command-description Redeem the short-lived, single-use credential that the SAML login handed to a
 * native client's loopback listener: the Zimbra Connector for Outlook (ZCO) or Zimbra Desktop. The caller proves
 * it started the login by presenting the verifier whose SHA-256 hash was sent as the challenge in the
 * RelayState. A ZCO caller (<b>client</b> absent or "zco") must also name the account it is signing in to.
 * A Zimbra Desktop caller (<b>client</b>="zd") may omit the account, in which case the account is taken from the
 * credential; if it names an account, that account must be the one the credential was issued for.
 * A credential can only be redeemed by the kind of client it was issued for.
 * On success the response is the same as <b>AuthResponse</b>. Every failure returns the same generic
 * authentication failure.
 */
@XmlRootElement(name=AccountConstants.E_EXCHANGE_AUTH_REQUEST)
@XmlType(propOrder = {})
public class ExchangeAuthRequest {

    /**
     * @zm-api-field-tag client
     * @zm-api-field-description The kind of client redeeming the credential.<br />
     * "zco": (default when absent) Zimbra Connector for Outlook. <b>account</b> is required.<br />
     * "zd": Zimbra Desktop. <b>account</b> is optional.<br />
     * Any other value is rejected with the generic authentication failure.
     */
    @XmlAttribute(name=AccountConstants.A_CLIENT /* client */, required=false)
    private String client;

    /**
     * @zm-api-field-tag credential
     * @zm-api-field-description The single-use credential handed to the loopback listener ("zcx1." followed by
     * 43 base64url characters)
     */
    @XmlElement(name=AccountConstants.E_CREDENTIAL /* credential */, required=true)
    private String credential;

    /**
     * @zm-api-field-tag verifier
     * @zm-api-field-description The PKCE-style verifier (43 base64url characters) whose SHA-256 hash was sent as
     * the challenge when the login was started
     */
    @XmlElement(name=AccountConstants.E_VERIFIER /* verifier */, required=true)
    private String verifier;

    /**
     * @zm-api-field-description The account the client is signing in to. Required for client "zco". Optional
     * for client "zd"; when present it must match the account the credential was issued for.
     */
    @XmlElement(name=AccountConstants.E_ACCOUNT /* account */, required=false)
    private AccountSelector account;

    /**
     * @zm-api-field-tag virtual-host
     * @zm-api-field-description if specified (in conjunction with by="name"), virtual-host is used to determine
     * the domain of the account name, if it does not include a domain component.
     */
    @XmlElement(name=AccountConstants.E_VIRTUAL_HOST /* virtualHost */, required=false)
    private String virtualHost;

    public ExchangeAuthRequest() {
    }

    public String getClient() { return client; }
    public ExchangeAuthRequest setClient(String client) { this.client = client; return this; }

    public String getCredential() { return credential; }
    public ExchangeAuthRequest setCredential(String credential) { this.credential = credential; return this; }

    public String getVerifier() { return verifier; }
    public ExchangeAuthRequest setVerifier(String verifier) { this.verifier = verifier; return this; }

    public AccountSelector getAccount() { return account; }
    public ExchangeAuthRequest setAccount(AccountSelector account) { this.account = account; return this; }

    public String getVirtualHost() { return virtualHost; }
    public ExchangeAuthRequest setVirtualHost(String virtualHost) { this.virtualHost = virtualHost; return this; }
}
