import base64
import json
import unittest
import xml.etree.ElementTree as ET
from cryptography.hazmat.primitives import serialization
from cryptography.hazmat.primitives.asymmetric import ec
from protocol import *


def encoded(data):
    return base64.urlsafe_b64encode(data).decode().rstrip("=")


def data_form(parent, values):
    form = ET.SubElement(parent, "{" + FORMS + "}x", {"type": "submit"})
    for key, value in values.items():
        field = ET.SubElement(form, "{" + FORMS + "}field", {"var": key})
        ET.SubElement(field, "{" + FORMS + "}value").text = value
    return form


class ProtocolTest(unittest.TestCase):
    def setUp(self):
        self.store = Store(":memory:")
        self.protocol = Protocol(self.store, "push.example.invalid")
        public = (
            ec.generate_private_key(ec.SECP256R1())
            .public_key()
            .public_bytes(
                serialization.Encoding.X962,
                serialization.PublicFormat.UncompressedPoint,
            )
        )
        self.values = {
            "FORM_TYPE": PROVIDER,
            "installation": "fixture-device-0001",
            "endpoint": "https://push.example/first",
            "p256dh": encoded(public),
            "auth": encoded(b"fixture-auth-key"),
        }

    def tearDown(self):
        self.store.db.close()

    def command(
        self,
        account="alice@example.invalid/phone",
        name="register-webpush",
        values=None,
        now=100,
    ):
        iq = ET.Element(
            "{" + COMPONENT + "}iq",
            {"type": "set", "from": account, "to": self.protocol.jid, "id": "fixture"},
        )
        command = ET.SubElement(
            iq, "{" + COMMANDS + "}command", {"node": name, "action": "execute"}
        )
        data_form(command, self.values if values is None else values)
        return self.protocol.handle(iq, now)

    def device(self):
        self.assertEqual(self.command().get("type"), "result")
        return self.store.db.execute("SELECT * FROM devices").fetchone()

    def publish(
        self,
        device,
        sender="example.invalid",
        secret=None,
        body="private message must not leave XMPP",
        now=101,
    ):
        iq = ET.Element(
            "{" + COMPONENT + "}iq",
            {"type": "set", "from": sender, "to": self.protocol.jid, "id": "notify"},
        )
        ps = ET.SubElement(iq, "{" + PUBSUB + "}pubsub")
        pub = ET.SubElement(ps, "{" + PUBSUB + "}publish", {"node": device["node"]})
        item = ET.SubElement(pub, "{" + PUBSUB + "}item")
        notification = ET.SubElement(item, "{" + PUSH + "}notification")
        ET.SubElement(notification, "body").text = body
        options = ET.SubElement(ps, "{" + PUBSUB + "}publish-options")
        data_form(
            options,
            {
                "FORM_TYPE": PUBSUB + "#publish-options",
                "secret": device["secret"] if secret is None else secret,
            },
        )
        return self.protocol.handle(iq, now)

    def test_registration_is_owned_by_authenticated_account_and_reuses_node_on_rotation(
        self,
    ):
        first = self.device()
        values = dict(self.values, endpoint="https://push.example/rotated")
        self.assertEqual(self.command(values=values, now=200).get("type"), "result")
        second = self.store.get(first["node"])
        self.assertEqual(second["account"], "alice@example.invalid")
        self.assertEqual(second["endpoint"], values["endpoint"])
        self.assertEqual(second["secret"], first["secret"])
        self.assertEqual(
            self.store.db.execute("SELECT COUNT(*) FROM devices").fetchone()[0], 1
        )

    def test_invalid_key_or_insecure_endpoint_cannot_be_registered(self):
        for change in (
            {"p256dh": encoded(b"\x04" + b"\0" * 64)},
            {"auth": "bad"},
            {"endpoint": "http://push.example/token"},
        ):
            with self.subTest(change=list(change)):
                self.assertEqual(
                    self.command(values=dict(self.values, **change)).get("type"),
                    "error",
                )
        self.assertEqual(
            self.store.db.execute("SELECT COUNT(*) FROM devices").fetchone()[0], 0
        )

    def test_only_account_server_with_matching_publish_secret_can_wake(self):
        device = self.device()
        for sender, secret in [
            ("mallory.example.invalid", None),
            ("alice@example.invalid/other", None),
            ("example.invalid", "wrong"),
        ]:
            with self.subTest(sender=sender):
                self.assertEqual(
                    self.publish(device, sender, secret).get("type"), "error"
                )
                self.assertIsNone(self.store.next_job(102))
        self.assertEqual(self.publish(device).get("type"), "result")
        self.assertIsNotNone(self.store.next_job(102))

    def test_http_payload_contains_only_an_opaque_node_version_and_time(self):
        device = self.device()
        self.publish(device)
        payload = json.loads(wake_payload(self.store.next_job(102)))
        self.assertEqual(set(payload), {"v", "node", "time", "urgent"})
        self.assertEqual(
            payload, {"v": 1, "node": device["node"], "time": 101000, "urgent": True}
        )

    def test_unregister_requires_only_installation_and_is_account_scoped(self):
        device = self.device()
        values = {k: self.values[k] for k in ("FORM_TYPE", "installation")}
        self.command("bob@example.invalid/phone", "unregister-webpush", values)
        self.assertIsNotNone(self.store.get(device["node"]))
        self.assertEqual(
            self.command(name="unregister-webpush", values=values).get("type"), "result"
        )
        self.assertIsNone(self.store.get(device["node"]))

    def test_inflight_completion_does_not_remove_a_newer_wake(self):
        device = self.device()
        self.publish(device)
        first = self.store.next_job(102)
        self.publish(device, now=103)
        self.store.delivered(first)
        self.assertIsNotNone(self.store.next_job(104))

    def test_gone_endpoint_does_not_delete_a_rotated_registration(self):
        device = self.device()
        self.publish(device)
        job = self.store.next_job(102)
        self.command(
            values=dict(self.values, endpoint="https://push.example/rotated"), now=103
        )
        self.store.gone(job)
        self.assertIsNotNone(self.store.get(device["node"]))

    def test_gone_result_cannot_delete_a_more_recent_identical_registration(self):
        device = self.device()
        self.publish(device)
        job = self.store.next_job(102)
        self.command(now=103)
        self.store.gone(job)
        self.assertIsNotNone(self.store.get(device["node"]))

    def test_priority_module_normal_wakes_do_not_demote_pending_urgent_work(self):
        device = self.device()
        self.protocol.priority_domains = frozenset(["example.invalid"])
        self.publish(device)
        self.assertFalse(self.store.next_job(102)["urgent"])
        self.store.enqueue(device["node"], 103, True)
        self.publish(device, now=104)
        self.assertTrue(self.store.next_job(105)["urgent"])
        self.assertTrue(json.loads(wake_payload(self.store.next_job(105)))["urgent"])

    def test_retry_and_queue_lifetimes_are_bounded(self):
        device = self.device()
        self.publish(device)
        now = 102
        for _ in range(13):
            job = self.store.next_job(now)
            self.assertIsNotNone(job)
            self.store.retry(job, now)
            row = self.store.db.execute("SELECT due FROM outbox").fetchone()
            if row is not None:
                now = row["due"]
        self.assertIsNone(self.store.next_job(now))
        self.publish(device, now=5000)
        self.assertIsNone(self.store.next_job(8601))


if __name__ == "__main__":
    unittest.main()
