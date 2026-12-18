# EULA backend proof of concept

This is a post-authentication backend POC. Clients must call the APIs and enforce
acceptance themselves; this does not prevent an authenticated session from using
other APIs. No EULA is configured by default.

## SOAP

Both operations use the `urn:zimbraAccount` namespace and require the
authenticated account (not a delegated account or administrator impersonation).

* `GetEulaDetailsRequest` returns `GetEulaDetailsResponse` with
  `acceptanceRequired="0"` when no EULA is configured or the current version
  was accepted. Otherwise it returns `acceptanceRequired="1"`, a `version`
  attribute and an `html` element containing the document as text.
* `AcceptEulaDetailsRequest` takes the displayed positive integer `version`.
  The server records the first acceptance time in UTC and returns
  `AcceptEulaDetailsResponse`. A changed or disabled EULA is an error; fetch
  it again. Retrying an accepted version preserves its original timestamp.

Clients must safely render the HTML in an appropriately sandboxed or sanitized
view; the SOAP response does not sanitize it.

## Publication

An eventual patch must call `EulaService.publish(version, html)` from trusted
server-side upgrade code using approved content. This POC does not include that
patch or any legal text. The method assigns no version automatically; every
content change needs a higher version. It writes the global LDAP attribute,
then explicitly flushes the config cache on each mailbox and mail-client
server and verifies the cached document. A failed flush or verification fails
publication; retry with the same version and content to retry invalidation
after LDAP replicas catch up. Do not treat publication as complete until every
server verifies successfully. The flush requires the servers' admin SOAP
services to be reachable.
Run the patch during a maintenance window if clients must not observe the
previous version during the update.

The attributes are marked immutable for ordinary Zimbra modification paths;
privileged direct LDAP access remains capable of changing them. Acceptance
uses an LDAP assertion to avoid overwriting a concurrent receipt and flushes
the account cache on each mailbox server. Cached reads reduce steady-state
LDAP traffic, but cache flushes and acceptance writes have a cost, and
replica lag or unavailable servers can still delay visibility. These behaviors,
schema upgrades, access controls, concurrent updates, and load must be tested
on a real deployment before production use.
