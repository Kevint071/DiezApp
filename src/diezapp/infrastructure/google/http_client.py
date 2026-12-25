"""HTTP client for Google Drive and the OAuth backend, loaded on first use.

httpx, truststore and the TLS context are among the slowest things the app can
load, and most launches never touch the network. Importing them here, on demand,
keeps them out of the startup path.
"""

import ssl
from functools import cache
from typing import TYPE_CHECKING

if TYPE_CHECKING:
    import httpx


@cache
def _ssl_context() -> ssl.SSLContext:
    # Windows' certifi-bundled CA store is often missing the local issuer
    # chain, so use the OS trust store instead.
    import truststore

    return truststore.SSLContext(ssl.PROTOCOL_TLS_CLIENT)


def open_client(timeout: float, **options) -> httpx.AsyncClient:
    import httpx

    return httpx.AsyncClient(timeout=timeout, verify=_ssl_context(), **options)
