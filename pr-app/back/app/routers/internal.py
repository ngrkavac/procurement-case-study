"""Service-to-service endpoints, guarded by a shared internal API key instead
of a user session. Called by invoice-app-back, not by any browser."""
from __future__ import annotations

from fastapi import APIRouter, Depends, HTTPException, status
from sqlalchemy.orm import Session

from ..db import get_db
from ..models import PurchaseRequest
from ..schemas import PurchaseRequestSummaryOut
from ..security import require_internal_key

router = APIRouter(
    prefix="/internal",
    tags=["internal"],
    dependencies=[Depends(require_internal_key)],
)


@router.get(
    "/purchase-requests/by-code/{request_code}",
    response_model=PurchaseRequestSummaryOut,
)
def get_purchase_request_by_code(
    request_code: str,
    db: Session = Depends(get_db),
) -> PurchaseRequest:
    pr = db.query(PurchaseRequest).filter_by(request_code=request_code).one_or_none()
    if not pr:
        raise HTTPException(status.HTTP_404_NOT_FOUND, "Purchase request not found")
    return pr