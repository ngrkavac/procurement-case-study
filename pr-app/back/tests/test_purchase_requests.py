"""Tests for `requested_amount` on PurchaseRequest — item 4's reconciliation
slice. Covers validation on create and that the field round-trips through
the API."""
from __future__ import annotations


def _payload(**overrides):
    body = {
        "request_name": "Laptops for the design team",
        "supplier_name": "Acme Supplies",
        "supplier_email": "sales@acme.com",
        "request_details": "5x laptops",
        "requested_amount": "5000.00",
    }
    body.update(overrides)
    return body


def test_create_pr_requires_positive_requested_amount(authed_client):
    resp = authed_client.post("/purchase-request-new", json=_payload(requested_amount="0"))

    assert resp.status_code == 422


def test_create_pr_rejects_negative_requested_amount(authed_client):
    resp = authed_client.post("/purchase-request-new", json=_payload(requested_amount="-100"))

    assert resp.status_code == 422


def test_create_and_fetch_pr_round_trips_requested_amount(authed_client):
    create_resp = authed_client.post("/purchase-request-new", json=_payload(requested_amount="1234.50"))

    assert create_resp.status_code == 201
    assert create_resp.json()["requested_amount"] == "1234.50"

    list_resp = authed_client.get("/purchase-request")
    assert list_resp.status_code == 200
    [pr] = [p for p in list_resp.json() if p["request_code"] == create_resp.json()["request_code"]]
    assert pr["requested_amount"] == "1234.50"