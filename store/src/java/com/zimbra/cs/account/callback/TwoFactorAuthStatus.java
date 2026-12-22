/*
 * ***** BEGIN LICENSE BLOCK *****
 *
 * Zimbra Collaboration Suite Server
 * Copyright (C) 2015, 2016 Synacor, Inc.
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
 *
 * ***** END LICENSE BLOCK *****
 */
package com.zimbra.cs.account.callback;

import java.util.Map;

import com.google.common.base.Strings;
import com.zimbra.common.account.ProvisioningConstants;
import com.zimbra.common.service.ServiceException;
import com.zimbra.common.util.ZimbraLog;
import com.zimbra.cs.account.Account;
import com.zimbra.cs.account.AttributeCallback;
import com.zimbra.cs.account.Cos;
import com.zimbra.cs.account.Entry;
import com.zimbra.cs.account.NamedEntry;
import com.zimbra.cs.account.Provisioning;
import com.zimbra.cs.extension.ExtensionUtil;
import com.zimbra.cs.service.account.OAuthProvider;
import com.zimbra.cs.service.account.OAuthRegistry;

public class TwoFactorAuthStatus extends AttributeCallback {

    @Override
    public void preModify(CallbackContext context, String attrName, Object attrValue, Map attrsToModify, Entry entry) throws ServiceException {
        boolean setting = "true".equalsIgnoreCase((String) attrValue);
        if (!context.isCreate() && attrName.equalsIgnoreCase(Provisioning.A_zimbraFeatureTwoFactorAuthRequired)
                && (entry instanceof Account || entry instanceof Cos)) {
            context.setData(CallbackContext.DataKey.PREVIOUS_TWO_FACTOR_REQUIRED,
                    Boolean.toString(entry.getBooleanAttr(Provisioning.A_zimbraFeatureTwoFactorAuthRequired, false)));
        }
        if (attrName.equals(Provisioning.A_zimbraFeatureTwoFactorAuthAvailable) && setting && !is2faExtensionInstalled()) {
            throw ServiceException.FAILURE("cannot make two-factor auth available because the extension is not deployed on this server", null);
        }
        if (entry instanceof Account) {
            Account account = (Account) entry;
            if (attrName.equals(Provisioning.A_zimbraFeatureTwoFactorAuthRequired) && !is2faAvailable(account, attrsToModify)
                    && setting) {
                throw ServiceException.FAILURE("cannot make two-factor auth required because is not available on this account", null);
            } else if (attrName.equals(Provisioning.A_zimbraFeatureTwoFactorAuthAvailable) && is2faRequired(account, attrsToModify)
                    && !setting) {
                throw ServiceException.FAILURE("cannot make two-factor auth unavailable because it is currently required on the account", null);
            } else if (attrName.equals(Provisioning.A_zimbraTwoFactorAuthEnabled) && !is2faAvailable(account, attrsToModify)
                    && setting) {
                throw ServiceException.FAILURE("cannot enable two-factor auth because it is not available on this account", null);
            } else if (attrName.equals(Provisioning.A_zimbraTwoFactorAuthEnabled) && setting && !has2faSecret(account, attrsToModify)) {
                throw ServiceException.FAILURE("cannot enable two-factor auth because a shared secret is unavailable", null);
            }
        } else if (entry instanceof Cos) {
            Cos cos = (Cos) entry;
            if (attrName.equals(Provisioning.A_zimbraFeatureTwoFactorAuthRequired) && !is2faAvailable(cos, attrsToModify)
                    && setting) {
                throw ServiceException.FAILURE("cannot make two-factor auth required because it is not available on this COS", null);
            } else if (attrName.equals(Provisioning.A_zimbraFeatureTwoFactorAuthAvailable) && is2faRequired(cos, attrsToModify)
                    && !setting) {
                throw ServiceException.FAILURE("cannot make two-factor auth unavailable because it is currently required on the COS", null);
            } else if (attrName.equals(Provisioning.A_zimbraFeatureTwoFactorAuthAvailable) && setting) {
                cos.unsetTwoFactorAuthLastReset();
            }
        }
    }

    private boolean has2faSecret(Account account, Map attrsToModify) {
        return !Strings.isNullOrEmpty(account.getTwoFactorAuthSecret());
    }

    private boolean setting2faAttr(Map attrs, String attr, String value) {
        String attrValue = (String) attrs.get(Provisioning.A_zimbraFeatureTwoFactorAuthAvailable);
        return attrValue != null ? attrValue.equals(value) : false;
    }

    private boolean is2faExtensionInstalled() {
        return ExtensionUtil.getExtension("twofactorauth") != null;
    }

    private boolean is2faAvailable(Account account, Map attrs) {
        boolean alreadyAvailable = account.isFeatureTwoFactorAuthAvailable();
        boolean settingNow = setting2faAttr(attrs, Provisioning.A_zimbraFeatureTwoFactorAuthAvailable, ProvisioningConstants.TRUE);
        boolean unsettingNow = setting2faAttr(attrs, Provisioning.A_zimbraFeatureTwoFactorAuthAvailable, ProvisioningConstants.FALSE);
        return alreadyAvailable ? !unsettingNow : settingNow;
    }

    private boolean is2faAvailable(Cos cos, Map attrs) {
        boolean alreadyAvailable = cos.isFeatureTwoFactorAuthAvailable();
        boolean settingNow = setting2faAttr(attrs, Provisioning.A_zimbraFeatureTwoFactorAuthAvailable, ProvisioningConstants.TRUE);
        boolean unsettingNow = setting2faAttr(attrs, Provisioning.A_zimbraFeatureTwoFactorAuthAvailable, ProvisioningConstants.FALSE);
        return alreadyAvailable ? !unsettingNow : settingNow;
    }

    private boolean is2faRequired(Account account, Map attrs) {
        boolean alreadyRequired = account.isFeatureTwoFactorAuthRequired();
        boolean settingNow = setting2faAttr(attrs, Provisioning.A_zimbraFeatureTwoFactorAuthRequired, ProvisioningConstants.TRUE);
        boolean unsettingNow = setting2faAttr(attrs, Provisioning.A_zimbraFeatureTwoFactorAuthRequired, ProvisioningConstants.FALSE);
        return alreadyRequired ? !unsettingNow : settingNow;
    }

    private boolean is2faRequired(Cos cos, Map attrs) {
        boolean alreadyRequired = cos.isFeatureTwoFactorAuthRequired();
        boolean settingNow = setting2faAttr(attrs, Provisioning.A_zimbraFeatureTwoFactorAuthRequired, ProvisioningConstants.TRUE);
        boolean unsettingNow = setting2faAttr(attrs, Provisioning.A_zimbraFeatureTwoFactorAuthRequired, ProvisioningConstants.FALSE);
        return alreadyRequired ? !unsettingNow : settingNow;
    }

    @Override
    public void postModify(CallbackContext context, String attrName, Entry entry) {
        boolean requirementEnabled = attrName.equalsIgnoreCase(Provisioning.A_zimbraFeatureTwoFactorAuthRequired)
                && "false".equals(context.getData(CallbackContext.DataKey.PREVIOUS_TWO_FACTOR_REQUIRED))
                && entry.getBooleanAttr(Provisioning.A_zimbraFeatureTwoFactorAuthRequired, false);
        if (!requirementEnabled) {
            return;
        }
        OAuthProvider provider = OAuthRegistry.getProvider();
        if (provider == null) {
            ZimbraLog.account.warn("2FA requirement enabled but no OAuth provider is registered for %s; "
                    + "OAuth refresh tokens were not revoked", ((NamedEntry) entry).getLabel());
            return;
        }
        try {
            provider.revokeForTwoFactorRequirement(entry);
        } catch (ServiceException e) {
            ZimbraLog.account.error("2FA requirement enabled but OAuth refresh-token revocation failed for %s",
                    ((NamedEntry) entry).getLabel(), e);
        }
    }

}
