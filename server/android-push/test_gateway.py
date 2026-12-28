import asyncio
import json
from types import SimpleNamespace
import unittest
from unittest.mock import patch
import xml.etree.ElementTree as ET
from requests import Response
from pywebpush import WebPushException
import gateway
import test_protocol
from protocol import *


class DeliveryTest(unittest.TestCase):
    def setUp(self):
        self.job = {
            "node": "opaque-fixture-node",
            "created": 123,
            "endpoint": "https://push.example/token",
            "p256dh": "fixture-public",
            "auth": "fixture-auth",
            "account": "must-not-leak@example.invalid",
        }
        self.config = {
            "vapid_key_file": "/private/fixture.pem",
            "vapid_subject": "mailto:admin@example.invalid",
        }

    def test_webpush_has_only_wake_metadata_and_uses_verified_transport(self):
        response = Response()
        response.status_code = 201
        with patch.object(gateway, "webpush", return_value=response) as send:
            self.assertEqual(gateway.send_status(self.job, self.config), 201)
        args, kwargs = send.call_args
        self.assertEqual(set(args[0]), {"endpoint", "keys"})
        self.assertEqual(
            json.loads(kwargs["data"]),
            {"v": 1, "node": self.job["node"], "time": 123000, "urgent": True},
        )
        self.assertIsInstance(kwargs["requests_session"], gateway.PublicHTTPS)
        self.assertEqual(kwargs["headers"]["Urgency"], "high")
        self.assertGreaterEqual(kwargs["ttl"], 86400)

    def test_legacy_unifiedpush_receives_the_same_opaque_wake_without_webpush_keys(
        self,
    ):
        job = dict(self.job, p256dh="", auth="")
        response = Response()
        response.status_code = 202
        with patch.object(gateway, "PublicHTTPS") as factory:
            factory.return_value.post.return_value = response
            self.assertEqual(gateway.send_status(job, self.config), 202)
            args, kwargs = factory.return_value.post.call_args
        self.assertEqual(
            json.loads(kwargs["data"]),
            {"v": 1, "node": job["node"], "time": 123000, "urgent": True},
        )
        self.assertEqual(kwargs["headers"]["Content-Type"], "application/octet-stream")

    def test_expired_endpoint_status_is_not_lost_because_response_is_falsey(self):
        response = Response()
        response.status_code = 410
        with patch.object(
            gateway,
            "webpush",
            side_effect=WebPushException("fixture", response=response),
        ):
            self.assertEqual(gateway.send_status(self.job, self.config), 410)


class ReconnectTest(unittest.TestCase):
    def test_disconnect_schedules_one_retry_and_stopping_prevents_new_retries(self):
        from unittest.mock import Mock

        component = SimpleNamespace(
            ready=True,
            stopping=False,
            reconnect_handle=None,
            reconnect_after_loss=Mock(),
        )
        loop = Mock()
        with patch.object(gateway.asyncio, "get_running_loop", return_value=loop):
            gateway.Component.disconnected_event(component, None)
            gateway.Component.disconnected_event(component, None)
            loop.call_later.assert_called_once_with(5, component.reconnect_after_loss)
            self.assertFalse(component.ready)
            component.stopping = True
            component.reconnect_handle = None
            gateway.Component.disconnected_event(component, None)
            self.assertEqual(loop.call_later.call_count, 1)

    def test_retry_connects_only_while_running(self):
        from unittest.mock import Mock

        component = SimpleNamespace(
            stopping=False, reconnect_handle=Mock(), connect=Mock()
        )
        gateway.Component.reconnect_after_loss(component)
        component.connect.assert_called_once()
        self.assertIsNone(component.reconnect_handle)
        component.stopping = True
        gateway.Component.reconnect_after_loss(component)
        self.assertEqual(component.connect.call_count, 1)


class RegistrationDeliveryTest(unittest.IsolatedAsyncioTestCase):
    async def test_registration_returns_success_only_after_push_service_accepts_delivery(
        self,
    ):
        for status in (201, 410, 0):
            with self.subTest(status=status):
                fixture = test_protocol.ProtocolTest()
                fixture.setUp()
                try:
                    request = ET.Element(
                        "{" + COMPONENT + "}iq",
                        {
                            "type": "set",
                            "from": "alice@example.invalid/phone",
                            "to": fixture.protocol.jid,
                            "id": "check",
                        },
                    )
                    command = ET.SubElement(
                        request,
                        "{" + COMMANDS + "}command",
                        {"node": "register-webpush", "action": "execute"},
                    )
                    from test_protocol import data_form

                    data_form(command, fixture.values)
                    component = SimpleNamespace()
                    component.protocol = fixture.protocol
                    component.config = {}
                    component.pending = set()
                    component.registration_slots = asyncio.Semaphore(1)
                    sent = []
                    component.send_raw = sent.append
                    with patch.object(
                        gateway, "send_status", return_value=status
                    ) as delivery_check:
                        await gateway.Component.handle_iq(
                            component, SimpleNamespace(xml=request)
                        )
                        delivery_check.assert_called_once()
                        self.assertEqual(delivery_check.call_args.args[2], "normal")
                    self.assertEqual(len(sent), 1)
                    reply = ET.fromstring(sent[0])
                    self.assertEqual(
                        reply.get("type"), "result" if status == 201 else "error"
                    )
                    count = fixture.store.db.execute(
                        "SELECT COUNT(*) FROM devices"
                    ).fetchone()[0]
                    self.assertEqual(count, 1 if status == 201 else 0)
                    self.assertFalse(component.pending)
                finally:
                    fixture.tearDown()

    async def test_operator_domain_restrictions_precede_any_http_request(self):
        fixture = test_protocol.ProtocolTest()
        fixture.setUp()
        try:
            fixture.protocol.allowed_domains = {"allowed.example.invalid"}
            with patch.object(gateway, "send_status") as send:
                self.assertEqual(fixture.command().get("type"), "error")
                send.assert_not_called()
            self.assertEqual(
                fixture.store.db.execute("SELECT COUNT(*) FROM devices").fetchone()[0],
                0,
            )
        finally:
            fixture.tearDown()


if __name__ == "__main__":
    unittest.main()
