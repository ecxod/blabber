"""Blabber Android XMPP -> Google Web Push / UnifiedPush gateway."""

import argparse
import asyncio
import json
import logging
import os
from pathlib import Path
import signal
import time
import xml.etree.ElementTree as ET

from pywebpush import webpush, WebPushException
from slixmpp import ComponentXMPP, JID
from slixmpp.xmlstream.handler import CoroutineCallback
from slixmpp.xmlstream.matcher import MatchXPath
from protocol import COMPONENT, COMMANDS, FORMS, Protocol, Store, wake_payload
from transport import PublicHTTPS, InvalidEndpoint

LOG = logging.getLogger("blabber-android-push")
TTL = 604800


def send_wake(job, config, urgency="high"):
    body = wake_payload(job)
    session = PublicHTTPS()
    if job["p256dh"]:
        response = webpush(
            {
                "endpoint": job["endpoint"],
                "keys": {"p256dh": job["p256dh"], "auth": job["auth"]},
            },
            data=body,
            vapid_private_key=config["vapid_key_file"],
            vapid_claims={"sub": config["vapid_subject"]},
            ttl=TTL,
            headers={"Urgency": urgency},
            requests_session=session,
        )
    else:
        response = session.post(
            job["endpoint"],
            data=body.encode(),
            headers={
                "Content-Type": "application/octet-stream",
                "TTL": str(TTL),
                "Urgency": urgency,
            },
        )
    return response.status_code


def send_status(job, config, urgency="high"):
    try:
        return send_wake(job, config, urgency)
    except WebPushException as error:
        response = error.response
        return response.status_code if response is not None else 0
    except (InvalidEndpoint, ValueError, TypeError):
        return 400
    except Exception:
        # Endpoint URLs, capability tokens and HTTP authorization never enter logs.
        return 0


class Component(ComponentXMPP):
    def __init__(self, config, protocol):
        secret = Path(config["component_secret_file"]).read_text().strip()
        super().__init__(
            config["component_jid"],
            secret,
            "127.0.0.1",
            config.get("component_port", 5347),
        )
        self.config, self.protocol = config, protocol
        self.ready = False
        self.stopping = False
        self.pending = set()
        self.reconnect_handle = None
        self.registration_slots = asyncio.Semaphore(4)
        self.register_handler(
            CoroutineCallback(
                "Android push requests",
                MatchXPath("{" + COMPONENT + "}iq"),
                self.handle_iq,
            )
        )
        self.add_event_handler("session_start", self.started)
        self.add_event_handler("disconnected", self.disconnected_event)

    def started(self, event):
        if self.reconnect_handle is not None:
            self.reconnect_handle.cancel()
            self.reconnect_handle = None
        self.ready = True
        LOG.info("Connected to local XMPP server")

    def disconnected_event(self, event):
        self.ready = False
        if not self.stopping and self.reconnect_handle is None:
            LOG.warning("Local XMPP connection lost; retrying in five seconds")
            self.reconnect_handle = asyncio.get_running_loop().call_later(
                5, self.reconnect_after_loss
            )

    def reconnect_after_loss(self):
        self.reconnect_handle = None
        if not self.stopping:
            self.connect()

    async def handle_iq(self, iq):
        task = asyncio.current_task()
        self.pending.add(task)
        try:
            response = self.protocol.handle(iq.xml)
            if response is None:
                return
            command = iq.xml.find("{" + COMMANDS + "}command")
            if (
                response.get("type") == "result"
                and command is not None
                and command.get("node") == "register-webpush"
            ):
                field = response.find(
                    "{"
                    + COMMANDS
                    + "}command/{"
                    + FORMS
                    + "}x/{"
                    + FORMS
                    + '}field[@var="node"]/{'
                    + FORMS
                    + "}value"
                )
                device = self.protocol.store.get(field.text)
                probe = dict(device)
                probe["created"] = time.time()
                probe["check"] = True
                async with self.registration_slots:
                    status = await asyncio.to_thread(
                        send_status, probe, self.config, "normal"
                    )
                if not 200 <= status < 300:
                    self.protocol.store.gone(probe)
                    response.set("type", "error")
                    for child in list(response):
                        response.remove(child)
                    error = ET.SubElement(
                        response,
                        "error",
                        {"type": "wait" if status == 0 or status >= 500 else "modify"},
                    )
                    ET.SubElement(
                        error,
                        (
                            "{urn:ietf:params:xml:ns:xmpp-stanzas}remote-server-timeout"
                            if status == 0 or status >= 500
                            else "{urn:ietf:params:xml:ns:xmpp-stanzas}not-acceptable"
                        ),
                    )
                    LOG.warning(
                        "Push registration delivery check failed (HTTP %s)", status
                    )
            self.send_raw(ET.tostring(response, encoding="unicode"))
        except Exception as error:
            LOG.error("Request processing failed (%s)", type(error).__name__)
        finally:
            self.pending.discard(task)


async def deliver(store, config, stopping):
    while not stopping.is_set():
        job = store.next_job(time.time())
        if job is None:
            try:
                await asyncio.wait_for(stopping.wait(), timeout=0.5)
            except asyncio.TimeoutError:
                pass
            continue
        status = await asyncio.to_thread(
            send_status, job, config, "high" if job["urgent"] else "normal"
        )
        if 200 <= status < 300:
            store.delivered(job)
        elif status in (404, 410):
            store.gone(job)
        elif status in (400, 401, 403):
            store.delivered(job)
            LOG.warning("Push service rejected delivery (HTTP %s)", status)
        else:
            store.retry(job, time.time())


async def run(config):
    os.umask(0o077)
    store = Store(config["database"])
    protocol = Protocol(
        store,
        config["component_jid"],
        config.get("allowed_domains", ["xmpp.de"]),
        config.get("priority_domains", ["xmpp.de"]),
    )
    component = Component(config, protocol)
    stopping = asyncio.Event()
    loop = asyncio.get_running_loop()
    for sig in (signal.SIGTERM, signal.SIGINT):
        loop.add_signal_handler(sig, stopping.set)
    component.connect()
    worker = asyncio.create_task(deliver(store, config, stopping))
    await stopping.wait()
    component.stopping = True
    if component.reconnect_handle is not None:
        component.reconnect_handle.cancel()
    await component.disconnect()
    await worker
    if component.pending:
        await asyncio.gather(*list(component.pending), return_exceptions=True)
    store.db.close()


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--config", required=True)
    args = parser.parse_args()
    logging.basicConfig(
        level=logging.WARNING, format="%(asctime)s %(name)s %(levelname)s %(message)s"
    )
    LOG.setLevel(logging.INFO)
    for name in ("slixmpp", "urllib3", "requests"):
        logging.getLogger(name).setLevel(logging.CRITICAL)
    config = json.loads(Path(args.config).read_text())
    if (
        not JID(config["component_jid"]).domain
        or "@" in config["component_jid"]
        or "/" in config["component_jid"]
    ):
        raise SystemExit("Invalid component JID")
    if not Path(config["vapid_key_file"]).is_file():
        raise SystemExit("VAPID key file missing")
    asyncio.run(run(config))
