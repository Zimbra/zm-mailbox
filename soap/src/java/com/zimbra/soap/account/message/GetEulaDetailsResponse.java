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
import javax.xml.bind.annotation.XmlElement;
import javax.xml.bind.annotation.XmlRootElement;

import com.zimbra.common.soap.AccountConstants;
import com.zimbra.soap.type.ZmBoolean;

/**
 * @zm-api-response-description Current EULA acceptance status and, when included, the current document.
 * If no EULA is configured, acceptance is not required and no document is returned.
 * The response does not distinguish an unconfigured EULA from an already accepted EULA without document inclusion.
 */
@XmlAccessorType(XmlAccessType.NONE)
@XmlRootElement(name = AccountConstants.E_GET_EULA_DETAILS_RESPONSE)
public class GetEulaDetailsResponse {
    /**
     * @zm-api-field-tag acceptance-required
     * @zm-api-field-description Whether the authenticated account must accept the current EULA.
     */
    @XmlAttribute(name = "acceptanceRequired", required = true)
    private ZmBoolean acceptanceRequired;

    /**
     * @zm-api-field-tag version
     * @zm-api-field-description Positive integer version of the returned current document; omitted when no
     * document is returned.
     */
    @XmlAttribute(name = "version")
    private Long version;

    /**
     * @zm-api-field-tag eula-html
     * @zm-api-field-description Current EULA HTML as text. Present when acceptance is required, or when
     * includeCurrent is true and an EULA is configured. Only the current document is available; an earlier
     * accepted version is not retained. Clients must render the HTML safely.
     */
    @XmlElement(name = "html")
    private String html;

    public Boolean isAcceptanceRequired() {
        return ZmBoolean.toBool(acceptanceRequired);
    }

    public void setAcceptanceRequired(boolean acceptanceRequired) {
        this.acceptanceRequired = ZmBoolean.fromBool(acceptanceRequired);
    }

    public Long getVersion() {
        return version;
    }

    public void setVersion(Long version) {
        this.version = version;
    }

    public String getHtml() {
        return html;
    }

    public void setHtml(String html) {
        this.html = html;
    }
}
