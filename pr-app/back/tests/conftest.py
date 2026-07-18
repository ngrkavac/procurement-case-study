"""First test infrastructure for pr-app/back: an in-memory SQLite DB swapped
in via FastAPI's dependency-override mechanism, so tests never touch Postgres."""
from __future__ import annotations

import os

os.environ.setdefault("INTERNAL_API_KEY", "test-internal-key")

import pytest
from fastapi.testclient import TestClient
from sqlalchemy import create_engine
from sqlalchemy.orm import sessionmaker
from sqlalchemy.pool import StaticPool

from app.db import Base, get_db
from app.main import app
from app.models import User
from app.security import current_user

engine = create_engine(
    "sqlite:///:memory:",
    connect_args={"check_same_thread": False},
    poolclass=StaticPool,
)
TestingSessionLocal = sessionmaker(bind=engine, autoflush=False, autocommit=False)


@pytest.fixture()
def db_session():
    Base.metadata.create_all(bind=engine)
    session = TestingSessionLocal()
    try:
        yield session
    finally:
        session.close()
        Base.metadata.drop_all(bind=engine)


@pytest.fixture()
def client(db_session):
    def override_get_db():
        yield db_session

    app.dependency_overrides[get_db] = override_get_db
    with TestClient(app) as test_client:
        yield test_client
    app.dependency_overrides.pop(get_db, None)


@pytest.fixture()
def authed_client(client):
    """A client that behaves as a logged-in user, bypassing the cookie/session
    flow — the new integration endpoints don't depend on *who* is logged in,
    just that someone is."""
    dummy_user = User(id=1, username="alice", password_hash="x", role="employee")
    app.dependency_overrides[current_user] = lambda: dummy_user
    yield client
    app.dependency_overrides.pop(current_user, None)