"""XEP-0357 wake gateway. The outgoing payload never contains message content."""

import base64
import json
import re
import secrets
import sqlite3
import time
import xml.etree.ElementTree as ET

from slixmpp import JID
from cryptography.hazmat.primitives.asymmetric import ec
from transport import endpoint_parts, InvalidEndpoint

COMPONENT = "jabber:component:accept"
COMMANDS = "http://jabber.org/protocol/commands"
FORMS = "jabber:x:data"
DISCO = "http://jabber.org/protocol/disco#info"
ITEMS = "http://jabber.org/protocol/disco#items"
PUBSUB = "http://jabber.org/protocol/pubsub"
PUSH = "urn:xmpp:push:0"
PROVIDER = "urn:blabber:webpush:1"
STANZAS = "urn:ietf:params:xml:ns:xmpp-stanzas"
PRIORITY = "tigase:push:priority:0"


class Rejected(ValueError):
    def __init__(self, condition="bad-request", kind="modify"):
        self.condition, self.kind = condition, kind


def form_values(form):
    if form is None or form.get("type") != "submit":
        raise Rejected()
    result = {}
    for field in form.findall("{" + FORMS + "}field"):
        name = field.get("var")
        values = field.findall("{" + FORMS + "}value")
        if not name or name in result or len(values) != 1:
            raise Rejected()
        result[name] = values[0].text or ""
    return result


def key_bytes(value, length):
    if not isinstance(value, str) or not re.fullmatch(r"[A-Za-z0-9_-]+={0,2}", value):
        raise Rejected()
    try:
        decoded = base64.b64decode(
            value.rstrip("=") + "=" * (-len(value.rstrip("=")) % 4),
            altchars=b"-_",
            validate=True,
        )
    except (ValueError, TypeError):
        raise Rejected() from None
    if len(decoded) != length:
        raise Rejected()
    return decoded


def installation_id(values):
    if values.get("FORM_TYPE") != PROVIDER:
        raise Rejected("not-acceptable")
    installation = values.get("installation", "")
    if not re.fullmatch(r"[a-zA-Z0-9_-]{16,128}", installation):
        raise Rejected()
    return installation


def registration(values):
    installation = installation_id(values)
    endpoint = values.get("endpoint", "")
    endpoint_parts(endpoint)
    public, auth = values.get("p256dh", ""), values.get("auth", "")
    if public or auth:
        encoded = key_bytes(public, 65)
        if encoded[0] != 4:
            raise Rejected()
        ec.EllipticCurvePublicKey.from_encoded_point(ec.SECP256R1(), encoded)
        key_bytes(auth, 16)
    return installation, endpoint, public, auth


class Store:
    def __init__(self, path):
        self.db = sqlite3.connect(path)
        self.db.row_factory = sqlite3.Row
        self.db.execute("PRAGMA foreign_keys=ON")
        self.db.execute("PRAGMA journal_mode=WAL")
        self.db.executescript("""
        CREATE TABLE IF NOT EXISTS devices (
          node TEXT PRIMARY KEY, account TEXT NOT NULL, installation TEXT NOT NULL,
          secret TEXT NOT NULL, endpoint TEXT NOT NULL, p256dh TEXT NOT NULL,
          auth TEXT NOT NULL, registered REAL NOT NULL, UNIQUE(account,installation));
        CREATE TABLE IF NOT EXISTS outbox (
          node TEXT PRIMARY KEY REFERENCES devices(node) ON DELETE CASCADE,
          created REAL NOT NULL, due REAL NOT NULL, expires REAL NOT NULL,
          attempts INTEGER NOT NULL, revision TEXT NOT NULL, urgent INTEGER NOT NULL DEFAULT 1);
        """)

        columns = {row[1] for row in self.db.execute("PRAGMA table_info(outbox)")}
        if "urgent" not in columns:
            self.db.execute(
                "ALTER TABLE outbox ADD COLUMN urgent INTEGER NOT NULL DEFAULT 1"
            )
            self.db.commit()

    def register(self, account, values, now):
        installation, endpoint, public, auth = registration(values)
        existing = self.db.execute(
            "SELECT * FROM devices WHERE account=? AND installation=?",
            (account, installation),
        ).fetchone()
        if not existing:
            count = self.db.execute(
                "SELECT COUNT(*) FROM devices WHERE account=?", (account,)
            ).fetchone()[0]
            total = self.db.execute("SELECT COUNT(*) FROM devices").fetchone()[0]
            if count >= 16 or total >= 100000:
                raise Rejected("resource-constraint", "wait")
        node = existing["node"] if existing else secrets.token_urlsafe(32)
        secret = existing["secret"] if existing else secrets.token_urlsafe(32)
        with self.db:
            self.db.execute(
                """INSERT INTO devices VALUES(?,?,?,?,?,?,?,?)
              ON CONFLICT(account,installation) DO UPDATE SET endpoint=excluded.endpoint,
              p256dh=excluded.p256dh,auth=excluded.auth,registered=excluded.registered""",
                (node, account, installation, secret, endpoint, public, auth, now),
            )
        return self.get(node)

    def get(self, node):
        return self.db.execute("SELECT * FROM devices WHERE node=?", (node,)).fetchone()

    def unregister(self, account, installation):
        with self.db:
            self.db.execute(
                "DELETE FROM devices WHERE account=? AND installation=?",
                (account, installation),
            )

    def enqueue(self, node, now, urgent=True):
        if (
            self.db.execute("SELECT COUNT(*) FROM outbox").fetchone()[0] >= 10000
            and not self.db.execute(
                "SELECT 1 FROM outbox WHERE node=?", (node,)
            ).fetchone()
        ):
            raise Rejected("resource-constraint", "wait")
        with self.db:
            self.db.execute(
                """INSERT INTO outbox(node,created,due,expires,attempts,revision,urgent) VALUES(?,?,?,?,0,?,?) ON CONFLICT(node)
              DO UPDATE SET created=excluded.created,due=MIN(outbox.due,excluded.due),
              expires=excluded.expires,attempts=0,revision=excluded.revision,urgent=MAX(outbox.urgent,excluded.urgent)""",
                (node, now, now, now + 3600, secrets.token_hex(16), int(urgent)),
            )

    def next_job(self, now):
        with self.db:
            self.db.execute("DELETE FROM outbox WHERE expires<=?", (now,))
        return self.db.execute(
            """SELECT outbox.*,devices.endpoint,devices.p256dh,devices.auth,devices.registered
          FROM outbox JOIN devices USING(node) WHERE due<=? ORDER BY due LIMIT 1""",
            (now,),
        ).fetchone()

    def delivered(self, job):
        with self.db:
            self.db.execute(
                "DELETE FROM outbox WHERE node=? AND revision=?",
                (job["node"], job["revision"]),
            )

    def gone(self, job):
        # Do not delete a newer registration when delivery used a rotated endpoint.
        with self.db:
            self.db.execute(
                "DELETE FROM devices WHERE node=? AND endpoint=? AND p256dh=? AND auth=? AND registered=?",
                (
                    job["node"],
                    job["endpoint"],
                    job["p256dh"],
                    job["auth"],
                    job["registered"],
                ),
            )

    def retry(self, job, now):
        with self.db:
            if job["attempts"] >= 12:
                self.delivered(job)
            else:
                self.db.execute(
                    """UPDATE outbox SET due=?,attempts=attempts+1
              WHERE node=? AND revision=?""",
                    (
                        now + min(300, 2 ** (job["attempts"] + 1)),
                        job["node"],
                        job["revision"],
                    ),
                )


def add_form(parent, values):
    form = ET.SubElement(parent, "{" + FORMS + "}x", {"type": "result"})
    for name, value in values.items():
        field = ET.SubElement(form, "{" + FORMS + "}field", {"var": name})
        ET.SubElement(field, "{" + FORMS + "}value").text = value


class Protocol:
    def __init__(self, store, jid, allowed_domains=None, priority_domains=()):
        self.store, self.jid = store, jid
        self.allowed_domains = (
            None if allowed_domains is None else frozenset(allowed_domains)
        )
        self.registrations = {}
        self.priority_domains = frozenset(priority_domains)

    def handle(self, request, now=None):
        if request.get("type") not in ("get", "set"):
            return None
        now = time.time() if now is None else now
        response = ET.Element(
            "{" + COMPONENT + "}iq",
            {
                "type": "result",
                "id": request.get("id", ""),
                "from": self.jid,
                "to": request.get("from", ""),
            },
        )
        try:
            if len(ET.tostring(request)) > 16000:
                raise Rejected("resource-constraint", "wait")
            sender = JID(request.get("from", ""))
            if not sender.domain or request.get("to", "").split("/")[0] != self.jid:
                raise Rejected("forbidden", "auth")
            if (
                request.get("type") == "get"
                and request.find("{" + DISCO + "}query") is not None
            ):
                query = ET.SubElement(response, "{" + DISCO + "}query")
                ET.SubElement(
                    query,
                    "{" + DISCO + "}identity",
                    {
                        "category": "pubsub",
                        "type": "push",
                        "name": "Blabber Android Push",
                    },
                )
                for feature in (PUSH, COMMANDS, DISCO, ITEMS, PROVIDER):
                    ET.SubElement(query, "{" + DISCO + "}feature", {"var": feature})
            elif (
                request.get("type") == "get"
                and request.find("{" + ITEMS + "}query") is not None
            ):
                ET.SubElement(response, "{" + ITEMS + "}query")
            elif (
                request.get("type") == "set"
                and request.find("{" + COMMANDS + "}command") is not None
            ):
                if not sender.user or (
                    self.allowed_domains is not None
                    and sender.domain not in self.allowed_domains
                ):
                    raise Rejected("not-authorized", "auth")
                self.command(
                    request.find("{" + COMMANDS + "}command"),
                    response,
                    sender.bare,
                    now,
                )
            elif (
                request.get("type") == "set"
                and request.find("{" + PUBSUB + "}pubsub") is not None
            ):
                self.publish(request, sender, now)
            else:
                raise Rejected("feature-not-implemented", "cancel")
        except (ValueError, TypeError, KeyError) as error:
            error = error if isinstance(error, Rejected) else Rejected()
            response.set("type", "error")
            for child in list(response):
                response.remove(child)
            tag = ET.SubElement(response, "error", {"type": error.kind})
            ET.SubElement(tag, "{" + STANZAS + "}" + error.condition)
        return response

    def command(self, command, response, account, now):
        name = command.get("node")
        if (
            name not in ("register-webpush", "unregister-webpush")
            or command.get("action", "execute") != "execute"
        ):
            raise Rejected("item-not-found", "cancel")
        values = form_values(command.find("{" + FORMS + "}x"))
        installation = installation_id(values)
        if len(self.registrations) > 10000:
            self.registrations = {
                a: entry
                for a, entry in self.registrations.items()
                if entry[0] > now - 60
            }
        stamp, count = self.registrations.get(account, (now, 0))
        if stamp < now - 60:
            stamp, count = now, 0
        if count >= 60:
            raise Rejected("resource-constraint", "wait")
        self.registrations[account] = (stamp, count + 1)
        result = ET.SubElement(
            response, "{" + COMMANDS + "}command", {"node": name, "status": "completed"}
        )
        if name == "unregister-webpush":
            self.store.unregister(account, installation)
        else:
            device = self.store.register(account, values, now)
            add_form(
                result,
                {"jid": self.jid, "node": device["node"], "secret": device["secret"]},
            )

    def publish(self, request, sender, now):
        pubsub = request.find("{" + PUBSUB + "}pubsub")
        publish = pubsub.find("{" + PUBSUB + "}publish")
        device = (
            self.store.get(publish.get("node", "")) if publish is not None else None
        )
        if not device:
            raise Rejected("item-not-found", "cancel")
        if str(sender) != JID(device["account"]).domain:
            raise Rejected("forbidden", "auth")
        values = form_values(
            pubsub.find("{" + PUBSUB + "}publish-options/{" + FORMS + "}x")
        )
        if not secrets.compare_digest(values.get("secret", ""), device["secret"]):
            raise Rejected("not-authorized", "auth")
        notification = publish.find("{" + PUBSUB + "}item/{" + PUSH + "}notification")
        if notification is None:
            raise Rejected()
        priority = notification.find("{" + PRIORITY + "}priority")
        urgent = str(sender) not in self.priority_domains
        if priority is not None:
            urgent = priority.text == "high"
        # Content, sender, account JID and encryption keys never enter the HTTP payload.
        self.store.enqueue(device["node"], now, urgent)


def wake_payload(job):
    payload = {
        "v": 1,
        "node": job["node"],
        "time": int(job["created"] * 1000),
        "urgent": bool(dict(job).get("urgent", True)),
    }
    if dict(job).get("check"):
        payload["check"] = True
    return json.dumps(payload, separators=(",", ":"))
