import socket
import ssl
import unittest
from transport import InvalidEndpoint, PublicHTTPS, endpoint_parts, public_addresses


def records(*addresses):
    return [
        (
            socket.AF_INET6 if ":" in address else socket.AF_INET,
            socket.SOCK_STREAM,
            6,
            "",
            (address, 443),
        )
        for address in addresses
    ]


class TransportTest(unittest.TestCase):
    def test_only_bounded_https_urls_without_credentials_are_accepted(self):
        for url in (
            "http://push.example/token",
            "https://u:p@push.example/token",
            "https://push.example/token#fragment",
            "https://push.example:0/token",
            "https://push.example:65536/token",
            "https://push.example/\r\nheader",
            "https://push.example/\\evil",
            "https:///missing-host",
        ):
            with self.subTest(url=url), self.assertRaises(InvalidEndpoint):
                endpoint_parts(url)
        self.assertEqual(
            endpoint_parts("https://PUSH.example:8443/token")[1:],
            ("push.example", 8443),
        )

    def test_private_local_and_special_addresses_are_rejected(self):
        for address in (
            "127.0.0.1",
            "10.0.0.1",
            "169.254.169.254",
            "192.168.1.1",
            "100.64.0.1",
            "0.0.0.0",
            "::1",
            "fe80::1",
            "fc00::1",
            "::ffff:127.0.0.1",
        ):
            with self.subTest(address=address), self.assertRaises(InvalidEndpoint):
                public_addresses("push.example", 443, lambda *a, **k: records(address))

    def test_mixed_or_empty_dns_answers_are_rejected(self):
        for addresses in ((), ("93.184.216.34", "127.0.0.1")):
            with self.assertRaises(InvalidEndpoint):
                public_addresses(
                    "push.example", 443, lambda *a, **k: records(*addresses)
                )

    def test_resolved_ip_is_pinned_and_original_tls_identity_is_verified(self):
        calls, pools = [], []

        class Wire:
            status = 307
            headers = {"Location": "https://127.0.0.1/internal"}

            def read(self, length):
                calls.append(("read", length))
                return b"not followed"

            def close(self):
                calls.append(("wire-close",))

        class Pool:
            def __init__(self, address, **kwargs):
                pools.append((address, kwargs))

            def urlopen(self, method, path, **kwargs):
                calls.append((method, path, kwargs))
                return Wire()

            def close(self):
                calls.append(("pool-close",))

        lookups = []

        def resolver(host, port, **kwargs):
            lookups.append((host, port))
            return records("93.184.216.34")

        response = PublicHTTPS(resolver, Pool).post(
            "https://push.example:8443/token?cap=example",
            data=b"encrypted",
            headers={"Authorization": "test-only"},
        )
        self.assertEqual(lookups, [("push.example", 8443)])
        self.assertEqual(pools[0][0], "93.184.216.34")
        self.assertEqual(pools[0][1]["server_hostname"], "push.example")
        self.assertEqual(pools[0][1]["assert_hostname"], "push.example")
        self.assertEqual(pools[0][1]["ssl_context"].verify_mode, ssl.CERT_REQUIRED)
        method, path, options = calls[0]
        self.assertEqual((method, path), ("POST", "/token?cap=example"))
        self.assertEqual(options["headers"]["Host"], "push.example:8443")
        self.assertFalse(options["redirect"])
        self.assertFalse(options["retries"])
        self.assertFalse(options["preload_content"])
        self.assertEqual(calls[1:], [("read", 16384), ("wire-close",), ("pool-close",)])
        self.assertEqual(response.status_code, 307)


if __name__ == "__main__":
    unittest.main()
