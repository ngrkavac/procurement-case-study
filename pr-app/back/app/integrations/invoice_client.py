"""Outbound call to invoice-app-back's internal, API-key-guarded endpoint.

Distinguishes "no invoices yet" (``[]``) from "invoice-app is unreachable"
(``None``) so the caller can render a graceful "unavailable" state instead of
an error, per docs/DESIGN.md's failure-handling posture for this direction."""
from __future__ import annotations

import os

import httpx

TIMEOUT = 2.0


def list_invoices_for_pr(request_code: str) -> list[dict] | None:
    base_url = os.environ.get("INVOICE_APP_BASE_URL")
    api_key = os.environ.get("INTERNAL_API_KEY")
    if not base_url or not api_key:
        return None
    try:
        response = httpx.get(
            f"{base_url}/internal/invoices",
            params={"purchaseRequestNumber": request_code},
            headers={"X-Internal-Api-Key": api_key},
            timeout=TIMEOUT,
        )
        response.raise_for_status()
        return response.json()
    except httpx.HTTPError:
        return None