import hashlib


def enroll(client, device_name="Test phone"):
    response = client.post(
        "/api/v1/devices/enroll",
        json={
            "enrollment_token": "test-enrollment-token-which-is-long-enough",
            "device_name": device_name,
        },
    )
    assert response.status_code == 200
    return response.json()


def auth(token):
    return {"Authorization": f"Bearer {token}"}


def test_health(client):
    response = client.get("/health")
    assert response.status_code == 200
    assert response.json()["status"] == "ok"


def test_enrollment_rejects_wrong_bootstrap_token(client):
    response = client.post(
        "/api/v1/devices/enroll",
        json={"enrollment_token": "wrong-enrollment-token-which-is-long", "device_name": "Phone"},
    )
    assert response.status_code == 401


def test_device_can_create_and_list_own_profiles(client):
    device = enroll(client)
    headers = auth(device["device_token"])
    created = client.post("/api/v1/profiles", json={"name": "Personal"}, headers=headers)
    assert created.status_code == 200
    listed = client.get("/api/v1/profiles", headers=headers)
    assert [item["id"] for item in listed.json()] == [created.json()["id"]]


def test_devices_cannot_access_each_others_profiles(client):
    first = enroll(client, "First phone")
    second = enroll(client, "Second phone")
    profile = client.post(
        "/api/v1/profiles", json={"name": "Private"}, headers=auth(first["device_token"])
    ).json()
    response = client.get(
        f"/api/v1/profiles/{profile['id']}/backups",
        headers=auth(second["device_token"]),
    )
    assert response.status_code == 404


def test_backup_upload_download_and_version_conflict(client):
    device = enroll(client)
    headers = auth(device["device_token"])
    profile = client.post("/api/v1/profiles", json={"name": "Personal"}, headers=headers).json()
    payload = b"opaque encrypted test payload"
    uploaded = client.put(
        f"/api/v1/profiles/{profile['id']}/backups/contacts",
        content=payload,
        headers={**headers, "X-Backup-Version": "1"},
    )
    assert uploaded.status_code == 200
    assert uploaded.json()["sha256"] == hashlib.sha256(payload).hexdigest()
    downloaded = client.get(
        f"/api/v1/profiles/{profile['id']}/backups/contacts", headers=headers
    )
    assert downloaded.content == payload
    duplicate = client.put(
        f"/api/v1/profiles/{profile['id']}/backups/contacts",
        content=payload,
        headers={**headers, "X-Backup-Version": "1"},
    )
    assert duplicate.status_code == 409


def test_device_can_revoke_its_own_token(client):
    device = enroll(client)
    revoked = client.delete("/api/v1/devices/me", headers=auth(device["device_token"]))
    assert revoked.status_code == 204
    rejected = client.get("/api/v1/profiles", headers=auth(device["device_token"]))
    assert rejected.status_code == 401
