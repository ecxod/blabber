# Android wake gateway (in development)

This component accepts XEP-0357 notifications and sends an opaque wake request to
the registered Google Web Push or UnifiedPush endpoint. Message content, sender,
account JID and XMPP credentials are never forwarded over HTTP. Blabber retrieves
its messages over its ordinary authenticated XMPP connection after waking.

The component uses a separate database, VAPID identity and component secret.
Existing Apple push deployments are independent. Private configuration, endpoint
URLs, subscription keys, component credentials and VAPID private keys belong
outside the checkout. Its data/configuration directories must be private and its
process must use a dedicated unprivileged user.

Run `python -m unittest -v test_transport test_protocol test_gateway` with the
pinned requirements. The transport requires Python 3.13 or newer. It resolves
HTTPS destinations once, rejects non-public addresses and pins the destination
IP while keeping TLS verification and SNI on the original hostname. Redirects
and environment proxies are disabled; response bodies are bounded.

`gateway.py --config /etc/blabber-android-push/config.json` expects paths/settings:

```json
{
  "component_jid": "push-android.xmpp.de",
  "component_port": 5347,
  "component_secret_file": "/etc/blabber-android-push/component.secret",
  "database": "/var/lib/blabber-android-push/registrations.sqlite3",
  "vapid_key_file": "/var/lib/blabber-android-push/vapid.pem",
  "vapid_subject": "mailto:admin@xmpp.de",
  "allowed_domains": ["xmpp.de"]
}
```

The existing Prosody deployment uses explicit include statements. Add only
`Include "conf.d/component_push_android-xmpp-de.cfg.lua";` to the root config,
with the dedicated component and its matching private secret in that file.
Validate the configuration, reload it and activate the new component with
`prosodyctl shell host activate push-android.xmpp.de`; a configuration reload
alone does not activate a newly added host. Existing Apple components remain
unchanged. The bundled SysV init script runs only this new gateway under its
own unprivileged user.

Only configured account domains can register. Additional XMPP account providers
need an explicit operator configuration. The production integration is not yet
released; this folder alone does not enable push in the Android app.

The `register-webpush` ad-hoc command accepts a submit data form with FORM_TYPE
`urn:blabber:webpush:1`, installation ID, endpoint URL and optional p256dh/auth Web
Push keys. Before returning node/secret/jid, the gateway requires the push service
to accept a delivery check. That check uses normal urgency; important queued
wakes use high urgency; priority-tag aware account domains use normal urgency for
read markers and other silent work. A normal wake never demotes queued urgent work. The client must then obtain an XEP-0357 enable result
from its account server before reporting registration as complete.

The `unregister-webpush` command needs only FORM_TYPE and installation ID. Push
publication must originate from the registered account's server and supply the
matching publish-options secret. Each queued wake contains only version, opaque
node, timestamp and urgency bit. Endpoint updates preserve the node, while asynchronous
completion uses revisions so it cannot discard a more recent wake or endpoint.
