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
import com.zimbra.soap.type.ZmBoolean;

/**
 * @zm-api-command-auth-required true
 * @zm-api-command-admin-auth-required false
 * @zm-api-command-description Get the current EULA acceptance status for the authenticated account.
 * Delegated requests and administrator impersonation are not allowed. The current document is returned when
 * acceptance is required, or when requested for read-only viewing. This operation does not record acceptance.
 */
@XmlAccessorType(XmlAccessType.NONE)
@XmlRootElement(name = AccountConstants.E_GET_EULA_DETAILS_REQUEST)
public class GetEulaDetailsRequest {
    /**
     * @zm-api-field-tag include-current
     * @zm-api-field-description Whether to return the current document even when it has already been accepted.
     * Defaults to false. This does not change the acceptance status or receipt.
     */
    @XmlAttribute(name = "includeCurrent")
    private ZmBoolean includeCurrent;

    public Boolean getIncludeCurrent() {
        return ZmBoolean.toBool(includeCurrent);
    }

    public void setIncludeCurrent(Boolean includeCurrent) {
        this.includeCurrent = ZmBoolean.fromBool(includeCurrent);
    }
}
