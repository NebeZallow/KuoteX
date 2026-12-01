"""Compatibility entry point for the MTProto proxy."""

if __package__:
    from .mtproto_transport.proxy import (
        MTProtoProxy, ProxyAuthError, ProxyConfig, ProxyStats,
        accept_with_secret, generate_secret, main, run,
    )
else:
    from mtproto_transport.proxy import (
        MTProtoProxy, ProxyAuthError, ProxyConfig, ProxyStats,
        accept_with_secret, generate_secret, main, run,
    )

__all__ = [
    "MTProtoProxy", "ProxyAuthError", "ProxyConfig", "ProxyStats",
    "accept_with_secret", "generate_secret", "main",
]

if __name__ == "__main__":
    run()
