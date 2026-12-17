from fastapi.testclient import TestClient


def headers(token):
    return {"Authorization": f"Bearer {token}"}


def test_account_register_login_and_enroll_phone(client):
    credentials = {"email": "tester@example.test", "password": "correct-horse-battery-staple"}
    registered = client.post("/api/v1/account/register", json=credentials)
    assert registered.status_code == 200
    account_token = registered.json()["account_token"]

    duplicate = client.post("/api/v1/account/register", json=credentials)
    assert duplicate.status_code == 409
    assert "already registered" in duplicate.json()["detail"]

    login = client.post("/api/v1/account/login", json=credentials)
    assert login.status_code == 200
    login_token = login.json()["account_token"]
    assert login_token != account_token

    old_session = client.post(
        "/api/v1/devices/enroll-account",
        json={"device_name": "Old session phone"},
        headers=headers(account_token),
    )
    assert old_session.status_code == 401

    enrolled = client.post(
        "/api/v1/devices/enroll-account",
        json={"device_name": "Pixel test"},
        headers=headers(login_token),
    )
    assert enrolled.status_code == 200
    device_token = enrolled.json()["device_token"]

    created = client.post("/api/v1/profiles", json={"name": "Personal"}, headers=headers(device_token))
    assert created.status_code == 200
    listed = client.get("/api/v1/profiles", headers=headers(device_token))
    assert [profile["name"] for profile in listed.json()] == ["Personal"]


def test_account_login_rejects_bad_password(client):
    client.post(
        "/api/v1/account/register",
        json={"email": "tester@example.test", "password": "correct-horse-battery-staple"},
    )
    response = client.post(
        "/api/v1/account/login",
        json={"email": "tester@example.test", "password": "incorrect-password"},
    )
    assert response.status_code == 401


def test_account_registration_requires_long_password(client):
    response = client.post(
        "/api/v1/account/register",
        json={"email": "tester@example.test", "password": "short"},
    )
    assert response.status_code == 422
