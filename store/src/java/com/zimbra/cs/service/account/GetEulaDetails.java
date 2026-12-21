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

import com.zimbra.common.service.ServiceException;
import com.zimbra.common.soap.AccountConstants;
import com.zimbra.common.soap.Element;
import com.zimbra.soap.ZimbraSoapContext;

/**
 * Returns acceptance status and, when requested, the current EULA document.
 */
public class GetEulaDetails extends AccountDocumentHandler {
    @Override
    public Element handle(Element request, Map<String, Object> context) throws ServiceException {
        ZimbraSoapContext zsc = getZimbraSoapContext(context);
        checkSelf(zsc);
        EulaService.EulaStatus status = EulaService.status(getAuthenticatedAccount(zsc));
        boolean includeCurrent = request.getAttributeBool("includeCurrent", false);
        Element response = zsc.createElement(AccountConstants.GET_EULA_DETAILS_RESPONSE);
        response.addAttribute("acceptanceRequired", status.acceptanceRequired);
        if (status.shouldIncludeDocument(includeCurrent)) {
            response.addAttribute("version", status.document.version);
            response.addElement("html").setText(status.document.value);
        }
        return response;
    }

    static void checkSelf(ZimbraSoapContext zsc) throws ServiceException {
        if (zsc.getAuthToken() == null || !zsc.getAuthToken().isZimbraUser()
                || zsc.getAuthToken().isDelegatedAuth() || zsc.isDelegatedRequest()) {
            throw ServiceException.PERM_DENIED("EULA operations require the authenticated account");
        }
    }
}
