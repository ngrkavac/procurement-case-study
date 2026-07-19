"""Tests for the PR-detail-view "linked invoices" endpoint, which composes a
call to invoice-app-back and must degrade gracefully if that call fails."""
from __future__ import annotations

from app import routers
from app.models import PurchaseRequest


def _make_pr(db_session) -> PurchaseRequest:
    pr = PurchaseRequest(
        request_author="alice",
        request_name="Laptops for the design team",
        request_code="PR-1",
        supplier_name="Acme Supplies",
        supplier_email="sales@acme.test",
        request_details="5x laptops",
        requested_amount=5000,
        request_approval_status="approved",
    )
    db_session.add(pr)
    db_session.commit()
    db_session.refresh(pr)
    return pr


def test_returns_invoices_when_present(authed_client, db_session, monkeypatch):
    pr = _make_pr(db_session)
    fake_invoices = [{"id": 1, "invoice_number": "INV-1", "invoice_status": "paid"}]
    monkeypatch.setattr(
        routers.purchase_requests,
        "list_invoices_for_pr",
        lambda request_code: fake_invoices,
    )

    resp = authed_client.get(f"/purchase-request/{pr.id}/invoices")

    assert resp.status_code == 200
    assert resp.json() == {"available": True, "invoices": fake_invoices}


def test_returns_empty_list_when_none_linked(authed_client, db_session, monkeypatch):
    pr = _make_pr(db_session)
    monkeypatch.setattr(
        routers.purchase_requests, "list_invoices_for_pr", lambda request_code: []
    )

    resp = authed_client.get(f"/purchase-request/{pr.id}/invoices")

    assert resp.status_code == 200
    assert resp.json() == {"available": True, "invoices": []}


def test_reports_unavailable_when_invoice_app_is_down(authed_client, db_session, monkeypatch):
    pr = _make_pr(db_session)
    monkeypatch.setattr(
        routers.purchase_requests, "list_invoices_for_pr", lambda request_code: None
    )

    resp = authed_client.get(f"/purchase-request/{pr.id}/invoices")

    assert resp.status_code == 200
    assert resp.json() == {"available": False, "invoices": []}


def test_404_for_unknown_pr(authed_client, db_session):
    resp = authed_client.get("/purchase-request/999/invoices")

    assert resp.status_code == 404