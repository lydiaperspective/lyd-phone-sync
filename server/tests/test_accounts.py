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


def test_web_dashboard_lists_account_profiles_and_downloads_ciphertext(client):
    credentials = {"email": "dashboard@example.test", "password": "correct-horse-battery-staple"}
    client.post("/api/v1/account/register", json=credentials)
    login = client.post("/api/v1/account/login", json=credentials)
    account_headers = headers(login.json()["account_token"])

    enrolled = client.post(
        "/api/v1/devices/enroll-account",
        json={"device_name": "Dashboard phone"},
        headers=account_headers,
    )
    device_token = enrolled.json()["device_token"]
    device_headers = headers(device_token)
    profile = client.post(
        "/api/v1/profiles", json={"name": "Personal"}, headers=device_headers
    ).json()

    ciphertext = b"LYD1-test-encrypted-payload"
    uploaded = client.put(
        f"/api/v1/profiles/{profile['id']}/backups/contacts",
        content=ciphertext,
        headers={**device_headers, "X-Backup-Version": "3"},
    )
    assert uploaded.status_code == 200

    listed = client.get("/api/v1/account/profiles", headers=account_headers)
    assert listed.status_code == 200
    assert listed.json()[0]["name"] == "Personal"
    assert listed.json()[0]["device_name"] == "Dashboard phone"

    backups = client.get(
        f"/api/v1/account/profiles/{profile['id']}/backups",
        headers=account_headers,
    )
    assert backups.status_code == 200
    assert backups.json()[0]["version"] == 3

    downloaded = client.get(
        f"/api/v1/account/profiles/{profile['id']}/backups/contacts/3",
        headers=account_headers,
    )
    assert downloaded.status_code == 200
    assert downloaded.content == ciphertext

    page = client.get("/dashboard")
    assert page.status_code == 200
    assert "Lyd Phone Sync" in page.text
    assert "default-src 'self'" in page.headers["content-security-policy"]
    assert client.get("/static/dashboard.js").status_code == 200


def test_web_dashboard_cannot_read_another_accounts_profiles(client):
    credentials = {"email": "owner@example.test", "password": "correct-horse-battery-staple"}
    client.post("/api/v1/account/register", json=credentials)
    owner_token = client.post("/api/v1/account/login", json=credentials).json()["account_token"]
    device = client.post(
        "/api/v1/devices/enroll-account",
        json={"device_name": "Owner phone"},
        headers=headers(owner_token),
    ).json()
    profile = client.post(
        "/api/v1/profiles", json={"name": "Private"}, headers=headers(device["device_token"])
    ).json()

    other_credentials = {"email": "other@example.test", "password": "another-correct-horse-battery"}
    client.post("/api/v1/account/register", json=other_credentials)
    other_token = client.post("/api/v1/account/login", json=other_credentials).json()["account_token"]

    denied = client.get(
        f"/api/v1/account/profiles/{profile['id']}/backups",
        headers=headers(other_token),
    )
    assert denied.status_code == 404


def test_account_logout_revokes_dashboard_session(client):
    credentials = {"email": "logout@example.test", "password": "correct-horse-battery-staple"}
    client.post("/api/v1/account/register", json=credentials)
    token = client.post("/api/v1/account/login", json=credentials).json()["account_token"]
    logged_out = client.post("/api/v1/account/logout", headers=headers(token))
    assert logged_out.status_code == 204
    assert client.get("/api/v1/account/profiles", headers=headers(token)).status_code == 401


def test_backup_retention_keeps_newest_versions_per_category(client, monkeypatch):
    from app.settings import settings

    monkeypatch.setattr(settings, "backup_versions_to_keep", 2)
    device = client.post(
        "/api/v1/devices/enroll",
        json={"enrollment_token": "test-enrollment-token-which-is-long-enough", "device_name": "Retention phone"},
    ).json()
    profile = client.post(
        "/api/v1/profiles", json={"name": "Retention"}, headers=headers(device["device_token"])
    ).json()
    for version in range(1, 5):
        response = client.put(
            f"/api/v1/profiles/{profile['id']}/backups/contacts",
            content=f"encrypted-{version}".encode(),
            headers={**headers(device["device_token"]), "X-Backup-Version": str(version)},
        )
        assert response.status_code == 200

    backups = client.get(
        f"/api/v1/profiles/{profile['id']}/backups",
        headers=headers(device["device_token"]),
    )
    assert [item["version"] for item in backups.json()] == [4, 3]
    assert client.get(
        f"/api/v1/profiles/{profile['id']}/backups/contacts/2",
        headers=headers(device["device_token"]),
    ).status_code == 404


def test_profile_delete_removes_backups_and_rejects_other_device(client):
    first = client.post(
        "/api/v1/devices/enroll",
        json={"enrollment_token": "test-enrollment-token-which-is-long-enough", "device_name": "First phone"},
    ).json()
    second = client.post(
        "/api/v1/devices/enroll",
        json={"enrollment_token": "test-enrollment-token-which-is-long-enough", "device_name": "Second phone"},
    ).json()
    profile = client.post(
        "/api/v1/profiles", json={"name": "Delete me"}, headers=headers(first["device_token"])
    ).json()
    upload = client.put(
        f"/api/v1/profiles/{profile['id']}/backups/contacts",
        content=b"opaque-ciphertext",
        headers={**headers(first["device_token"]), "X-Backup-Version": "1"},
    )
    assert upload.status_code == 200

    forbidden = client.delete(
        f"/api/v1/profiles/{profile['id']}", headers=headers(second["device_token"])
    )
    assert forbidden.status_code == 404

    deleted = client.delete(
        f"/api/v1/profiles/{profile['id']}", headers=headers(first["device_token"])
    )
    assert deleted.status_code == 204
    assert client.get(
        f"/api/v1/profiles/{profile['id']}/backups", headers=headers(first["device_token"])
    ).status_code == 404
