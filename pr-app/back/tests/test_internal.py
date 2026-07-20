"""Contract tests for the internal, API-key-guarded PR lookup endpoint."""
from __future__ import annotations

from app.models import PurchaseRequest

INTERNAL_KEY = "test-internal-key"


def _make_pr(db_session, **overrides) -> PurchaseRequest:
    pr = PurchaseRequest(
        request_author="alice",
        request_name="Laptops for the design team",
        request_code=overrides.pop("request_code", "PR-1"),
        supplier_name="Acme Supplies",
        supplier_email="sales@acme.test",
        request_details="5x laptops",
        requested_amount=overrides.pop("requested_amount", 5000),
        request_approval_status=overrides.pop("request_approval_status", "approved"),
    )
    db_session.add(pr)
    db_session.commit()
    db_session.refresh(pr)
    return pr


def test_by_code_found(client, db_session):
    _make_pr(db_session, request_code="PR-1")

    resp = client.get(
        "/internal/purchase-requests/by-code/PR-1",
        headers={"X-Internal-Api-Key": INTERNAL_KEY},
    )

    assert resp.status_code == 200
    body = resp.json()
    assert body["request_code"] == "PR-1"
    assert body["request_approval_status"] == "approved"


def test_by_code_not_found(client, db_session):
    resp = client.get(
        "/internal/purchase-requests/by-code/PR-999",
        headers={"X-Internal-Api-Key": INTERNAL_KEY},
    )

    assert resp.status_code == 404


def test_by_code_rejects_missing_key(client, db_session):
    _make_pr(db_session, request_code="PR-1")

    resp = client.get("/internal/purchase-requests/by-code/PR-1")

    assert resp.status_code == 401


def test_by_code_rejects_wrong_key(client, db_session):
    _make_pr(db_session, request_code="PR-1")

    resp = client.get(
        "/internal/purchase-requests/by-code/PR-1",
        headers={"X-Internal-Api-Key": "wrong-key"},
    )

    assert resp.status_code == 401