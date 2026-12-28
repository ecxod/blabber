"""HTTPS delivery for Web Push, with public DNS addresses pinned for each request."""

import ipaddress
import socket
import ssl
from urllib.parse import urlsplit

import requests
import urllib3


class InvalidEndpoint(ValueError):
    pass


def endpoint_parts(url):
    if not isinstance(url, str) or not 1 <= len(url) <= 8192:
        raise InvalidEndpoint("Invalid endpoint")
    if any(ord(c) < 33 or ord(c) == 127 for c in url) or "\\" in url:
        raise InvalidEndpoint("Invalid endpoint")
    try:
        parts = urlsplit(url)
        port = parts.port if parts.port is not None else 443
        host = (parts.hostname or "").encode("idna").decode("ascii").lower().rstrip(".")
    except (ValueError, UnicodeError):
        raise InvalidEndpoint("Invalid endpoint") from None
    if (
        parts.scheme != "https"
        or not host
        or parts.username is not None
        or parts.password is not None
        or parts.fragment
    ):
        raise InvalidEndpoint("HTTPS endpoint without credentials required")
    if not 1 <= port <= 65535:
        raise InvalidEndpoint("Invalid port")
    return parts, host, port


def public_addresses(host, port, resolver=socket.getaddrinfo):
    try:
        records = resolver(host, port, type=socket.SOCK_STREAM)
        addresses = list(dict.fromkeys(r[4][0] for r in records))
        if not addresses or any(
            not ipaddress.ip_address(a).is_global for a in addresses
        ):
            raise InvalidEndpoint("Public destination required")
    except (ValueError, OSError):
        raise InvalidEndpoint("Public destination required") from None
    return addresses


class PublicHTTPS:
    """The small requests-session interface used by pywebpush.

    Resolve once, reject private/special addresses, connect to the selected IP,
    and verify TLS against the original hostname. Redirects and environment
    proxies are never used. This also prevents a second DNS lookup from changing
    the destination between validation and connection.
    """

    def __init__(
        self, resolver=socket.getaddrinfo, pool_factory=urllib3.HTTPSConnectionPool
    ):
        self.resolver = resolver
        self.pool_factory = pool_factory

    def post(self, url, data=None, headers=None, timeout=10, **kwargs):
        if kwargs:
            raise InvalidEndpoint("Unsupported request options")
        parts, host, port = endpoint_parts(url)
        addresses = public_addresses(host, port, self.resolver)
        pool = self.pool_factory(
            addresses[0],
            port=port,
            server_hostname=host,
            assert_hostname=host,
            ssl_context=ssl.create_default_context(),
            maxsize=1,
            block=True,
        )
        wire_headers = dict(headers or {})
        host_header = "[" + host + "]" if ":" in host else host
        wire_headers["Host"] = (
            host_header if port == 443 else host_header + ":" + str(port)
        )
        path = (parts.path or "/") + ("?" + parts.query if parts.query else "")
        try:
            wire = pool.urlopen(
                "POST",
                path,
                body=data,
                headers=wire_headers,
                redirect=False,
                retries=False,
                timeout=urllib3.Timeout(connect=5, read=10),
                preload_content=False,
            )
            response = requests.Response()
            response.status_code = wire.status
            response.headers.update(wire.headers)
            try:
                response._content = wire.read(16384)
            finally:
                wire.close()
            response.url = url
            return response
        finally:
            pool.close()
