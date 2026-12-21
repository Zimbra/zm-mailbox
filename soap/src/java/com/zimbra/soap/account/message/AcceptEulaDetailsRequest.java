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

import javax.xml.bind.annotation.XmlAccessType;
import javax.xml.bind.annotation.XmlAccessorType;
import javax.xml.bind.annotation.XmlAttribute;
import javax.xml.bind.annotation.XmlRootElement;

import com.zimbra.common.soap.AccountConstants;

/**
 * @zm-api-command-auth-required true
 * @zm-api-command-admin-auth-required false
 * @zm-api-command-description Record explicit acceptance of the displayed current EULA for the authenticated
 * account. Delegated requests and administrator impersonation are not allowed. The server generates the UTC
 * acceptance timestamp; retries of the same accepted version preserve it. A changed or unconfigured EULA
 * results in a fault; fetch the current status again. An earlier receipt may have been stored if the EULA
 * changed during the operation.
 */
@XmlAccessorType(XmlAccessType.NONE)
@XmlRootElement(name = AccountConstants.E_ACCEPT_EULA_DETAILS_REQUEST)
public class AcceptEulaDetailsRequest {
    /**
     * @zm-api-field-tag version
     * @zm-api-field-description Positive integer version of the EULA displayed and explicitly accepted.
     */
    @XmlAttribute(name = "version", required = true)
    private long version;

    public long getVersion() {
        return version;
    }

    public void setVersion(long version) {
        this.version = version;
    }
}
